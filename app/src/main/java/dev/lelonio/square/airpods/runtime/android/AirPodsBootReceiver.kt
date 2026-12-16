// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent

/** Boot and replacement have a private entry. Bluetooth is sent by a separate privileged UID. */
class AirPodsBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED)
            restoreControls()
    }
}

class AirPodsConnectionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED &&
            intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) == BluetoothProfile.STATE_CONNECTED)
            restoreControls(connectionEvent = true,
                newLink = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1) in
                    setOf(BluetoothProfile.STATE_CONNECTING, BluetoothProfile.STATE_DISCONNECTED))
    }
}

private fun BroadcastReceiver.restoreControls(connectionEvent: Boolean = false, newLink: Boolean = false) {
    val runtime = AirPodsAndroidRuntime.get() ?: return
    val pending = goAsync()
    runtime.onSystemRestart(connectionEvent, newLink) { pending?.finish() }
}

internal fun setConnectionReceiverEnabled(context: Context, enabled: Boolean) {
    val manager = context.packageManager
    val component = ComponentName(context, AirPodsConnectionReceiver::class.java)
    val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT // disabled in the manifest
    runCatching {
        if (manager.getComponentEnabledSetting(component) != state)
            manager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
    }
}
