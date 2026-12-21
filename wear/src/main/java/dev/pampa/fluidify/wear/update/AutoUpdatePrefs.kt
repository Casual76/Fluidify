package dev.pampa.fluidify.wear.update

import android.content.Context
import android.content.SharedPreferences
import dev.pampa.fluidify.wear.link.PhoneLink

/**
 * Whether updates install by themselves, as the phone last said (see Hello.autoUpdate).
 *
 * One choice for the two, made on the phone, as for the release line ([UpdateChannelPrefs]): "off"
 * there used to leave the watch's own weekly check on. Null when the phone has not said, which is a
 * phone of before the field: the watch's own switch then decides, as it always did.
 */
internal object AutoUpdatePrefs {
    /** The key, in the same preferences as the channel. */
    const val KEY = "auto_update_phone"

    fun fromPhone(context: Context): Boolean? =
        context.getSharedPreferences(PhoneLink.PREFS, Context.MODE_PRIVATE)
            .let { if (it.contains(KEY)) it.getBoolean(KEY, true) else null }

    /** Writes down what a hello said; one that says nothing gives the choice back to the watch. */
    fun remember(editor: SharedPreferences.Editor, choice: Boolean?): SharedPreferences.Editor =
        if (choice == null) editor.remove(KEY) else editor.putBoolean(KEY, choice)
}
