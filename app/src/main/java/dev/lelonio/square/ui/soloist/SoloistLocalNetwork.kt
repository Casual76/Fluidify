// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.soloist

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Whether another device can find this one, which is what the pairing waits for (G3-13): with no Wi-Fi the
 * guide used to start all the same and wait ten minutes for something that could not come.
 *
 * Read from the interfaces and not from `ConnectivityManager`: a phone that is itself the hotspot the computer
 * is on has no Wi-Fi network as Android counts them, and pairing there works.
 */
internal object SoloistLocalNetwork {
    /** The names Android gives to Wi-Fi, to its own hotspot, to a cable and to USB or Bluetooth sharing; mobile data has others. */
    private val shared = listOf("wlan", "swlan", "wifi", "softap", "ap", "eth", "rndis", "usb", "ncm", "bt-pan")

    fun shares(name: String, up: Boolean, addresses: List<java.net.InetAddress>): Boolean =
        up && shared.any(name::startsWith) && addresses.any { it is Inet4Address && !it.isLoopbackAddress }

    fun present(): Boolean = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .any { shares(it.name, it.isUp, it.inetAddresses.toList()) }
        // Not known is not «no»: the guide then behaves as before.
    }.getOrDefault(true)

    /** Android's own panel over the guide, or its Wi-Fi page where there is no panel. */
    fun openWifi(context: Context) {
        val panel = if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
        runCatching { context.startActivity(Intent(panel)) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } }
    }
}

/** What answers whether there is such a network: a test's own word in place of the machine's. */
internal val LocalSoloistNetworkPresent = staticCompositionLocalOf<() -> Boolean> { SoloistLocalNetwork::present }

/** [SoloistLocalNetwork.present] while the guide is on screen, read again every two seconds. */
@Composable
internal fun rememberSoloistLocalNetwork(): State<Boolean> {
    val present = LocalSoloistNetworkPresent.current
    return produceState(true, present) {
        while (true) {
            value = withContext(Dispatchers.IO) { present() }
            delay(2_000)
        }
    }
}
