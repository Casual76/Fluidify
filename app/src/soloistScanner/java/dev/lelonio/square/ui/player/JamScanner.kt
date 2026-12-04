// SPDX-License-Identifier: GPL-3.0-or-later
// Only in the builds that carry Soloist (-Pfluidify.soloist=true): Google's
// code scanner for joining a Jam, as Square does it (7ae478f6). The builds
// without Soloist have a stub (src/noSoloistScanner) and none of this code.
package dev.lelonio.square.ui.player

import android.content.Context
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import dev.lelonio.square.playback.soloist.Jam

/**
 * Google's code scanner (Play services): it scans in a screen of its own and
 * hands back only the code, so Fluidify needs no camera permission. ML Kit is
 * started here, at the first scan (its start-up provider is removed from the
 * manifest); the scanner's module is installed by Play services if missing.
 */
internal object JamScanner {
    const val AVAILABLE = true

    /** Third-party code this build carries for the scanner (shown with Soloist's licences). */
    val licences: List<Pair<String, String>> = listOf(
        "Google Play services code scanner, ML Kit" to "Android SDK License (Google, proprietary)",
        "Google datatransport" to "Apache-2.0",
    )

    fun scan(context: Context, onToken: (String) -> Unit, onProblem: (JamScanProblem) -> Unit) {
        val app = context.applicationContext
        runCatching {
            MlKitContext.initializeIfNeeded(app)
            val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
            // The Activity's context: the scanner's screen opens over it.
            val scanner = GmsBarcodeScanning.getClient(context, options)
            val modules = ModuleInstall.getClient(app)
            modules.areModulesAvailable(scanner)
                .addOnSuccessListener { availability ->
                    if (availability.areModulesAvailable()) {
                        startScan(scanner, onToken, onProblem)
                    } else {
                        // Play services downloads the scanner once; the next tap scans.
                        onProblem(JamScanProblem.INSTALLING)
                        modules.installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build())
                            .addOnFailureListener { onProblem(JamScanProblem.FAILED) }
                    }
                }
                .addOnFailureListener { onProblem(JamScanProblem.FAILED) }
        }.onFailure { onProblem(JamScanProblem.FAILED) }
    }

    private fun startScan(
        scanner: com.google.mlkit.vision.codescanner.GmsBarcodeScanner,
        onToken: (String) -> Unit,
        onProblem: (JamScanProblem) -> Unit,
    ) {
        scanner.startScan()
            .addOnSuccessListener { barcode ->
                val token = Jam.tokenIn(barcode.rawValue)
                if (token != null) onToken(token) else onProblem(JamScanProblem.NOT_A_JAM)
            }
            .addOnCanceledListener { onProblem(JamScanProblem.CANCELLED) }
            .addOnFailureListener { onProblem(JamScanProblem.FAILED) }
    }
}
