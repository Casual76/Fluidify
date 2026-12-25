package dev.pampa.fluidify.wear.update

import dev.pampa.fluidify.wear.BuildConfig
import dev.pampa.fluidify.wear.protocol.Hello

/**
 * A version with its code, which tells two builds of one release apart. To be read, never compared.
 * Its spaces do not break: on a small watch the code stays on the line of its version.
 */
private fun shownVersion(name: String, code: Long): String = if (code > 0) "$name\u00A0·\u00A0$code" else name

val shownWatchVersion: String get() = shownVersion(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong())

/** The phone's, from what it already says in its hello. */
val Hello.shownVersion: String get() = shownVersion(versionName, versionCode)
