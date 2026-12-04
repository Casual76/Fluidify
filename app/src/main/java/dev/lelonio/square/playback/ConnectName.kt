package dev.lelonio.square.playback

import android.content.Context

/**
 * What this phone is called in Spotify's device list (R13, from Square cec76126
 * and 6de91320 by Lelonio): the phone's own name with the app's after it,
 * "Galaxy S25 (Fluidify)".
 *
 * It used to be the bare model, "SM-S931B", which is also what Spotify's own app
 * on the same phone can be listed as: two rows that look alike, and a tap that
 * sent the music to the wrong one. The phone's name is the same one Soloist's
 * device carries ("Galaxy S25 · Soloist (Fluidify)", see SoloistConnectName), so
 * the two read as two players of the same phone. The test copy (`.e4`) says
 * "(Fluidify prova)", so the account tells it apart from the real app.
 */
object ConnectName {
    /** Spotify trims longer names; the suffix is kept whole. */
    const val MAX_LENGTH = 64

    fun of(phone: String?, testBuild: Boolean): String {
        val suffix = if (testBuild) " (Fluidify prova)" else " (Fluidify)"
        val name = phone?.replace(Regex("[\\p{Cntrl}]"), "")?.trim().orEmpty().ifEmpty { "Android" }
        return name.take(MAX_LENGTH - suffix.length).trimEnd() + suffix
    }

    fun of(context: Context): String =
        of(dev.lelonio.square.playback.soloist.phoneName(context), isTestBuild(context.packageName))

    /** The test copy that installs beside the real app (`dev.pampa.fluidify.e4`). */
    fun isTestBuild(packageName: String): Boolean = packageName.endsWith(".e4")
}
