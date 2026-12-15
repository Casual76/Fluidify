package dev.lelonio.square.airpods.runtime

import android.content.Context
import dev.lelonio.square.airpods.runtime.android.AirPodsAndroidController
import dev.lelonio.square.airpods.runtime.android.AirPodsAndroidRuntime
import kotlinx.coroutines.flow.StateFlow

/** Installs the normal product host. Availability is separate from authorization:
 * automatic discovery requires a Bluetooth grant and live profile facts. Device
 * controls still require verification. Installing this host starts no session.
 */
internal object AirPodsApplicationStartup {
    fun install(
        context: Context,
        visibility: StateFlow<Boolean>,
        mediaFactory: () -> AirPodsMediaPort,
    ): Result<AirPodsAndroidController> = runCatching {
        AirPodsAndroidRuntime.install(
            context,
            visibility,
            conformance = { true },
            mediaFactory = mediaFactory,
        )
    }
}
