package dev.pampa.fluidify.wear.standalone

import android.bluetooth.BluetoothManager
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.os.Build
import android.provider.Settings

/**
 * What the watch is called in the account's device list.
 *
 * The name the person knows it by — the one in the watch's own "About" screen, "Galaxy Watch7" —
 * not the model code: the tests found the watch in Spotify's picker as "SM-L310". Taken from the
 * system's device name, then the Bluetooth name, then the model; the short serial a Galaxy Watch
 * puts in brackets after its name is left out, since nobody picks a speaker by its serial.
 */
object WatchName {

    fun of(context: Context): String {
        val candidates = sequence {
            yield(runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull())
            yield(
                // The adapter's name needs BLUETOOTH_CONNECT; without it the next candidate answers.
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                    runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.name }.getOrNull()
                } else {
                    null
                },
            )
            yield(Build.MODEL)
        }
        return candidates.mapNotNull { it?.let(::clean) }.firstOrNull() ?: FALLBACK
    }

    /**
     * The name in the account's device list (R13): the watch's own name and the app's after it,
     * "Galaxy Watch7 (Fluidify)", so it is not taken for Spotify's own watch app; the test copy
     * (`.e4`) says "(Fluidify prova)", as the phone does.
     */
    fun connectName(context: Context): String = withApp(of(context), context.packageName.endsWith(".e4"))

    fun withApp(name: String, testBuild: Boolean): String {
        val suffix = if (testBuild) " (Fluidify prova)" else " (Fluidify)"
        return name.take(MAX_LENGTH - suffix.length).trimEnd() + suffix
    }

    /** Spotify trims longer names; the suffix is kept whole. */
    private const val MAX_LENGTH = 64

    /** "Galaxy Watch7 (L5LJ)" → "Galaxy Watch7"; blank → null. */
    fun clean(name: String): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        return SERIAL_SUFFIX.replace(trimmed, "").trim().ifEmpty { trimmed }
    }

    private val SERIAL_SUFFIX = Regex("""\s*\([A-Za-z0-9]{2,6}\)$""")
    private const val FALLBACK = "Wear OS"
}
