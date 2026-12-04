package dev.pampa.fluidify.wear.standalone

import android.content.Context
import dev.lelonio.square.playback.ConnectName

/** The model shown in the account's device list when the watch plays on its own. */
object WatchName {
    fun connectName(context: Context): String = ConnectName.of(context, fallback = "Wear OS")
}
