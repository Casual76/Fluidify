// SPDX-License-Identifier: GPL-3.0-or-later
// The prefs keys and levels are Square's (SoloistRuntime.writeQuality, fa0666d7,
// 6de91320), found by spotatui; the Wi-Fi/mobile policy is Fluidify's.
package dev.lelonio.square.playback.soloist

import java.io.File

/**
 * Soloist's stream quality, as the level it reads from its per-account prefs.
 * Observed behaviour, not a documented interface (risk R9 of the plan):
 * checked again with every new Soloist build.
 */
enum class SoloistQuality(val level: Int) {
    /** About 96 kbps. */
    NORMAL(2),

    /** About 160 kbps. */
    HIGH(3),

    /** About 320 kbps. */
    VERY_HIGH(4),

    /** FLAC, up to 24 bit / 44.1 kHz where the account has it. */
    LOSSLESS(5),
    ;

    companion object {
        fun ofLevel(level: Int): SoloistQuality? = entries.firstOrNull { it.level == level }
    }
}

/** One network's choice: Spotify's «Automatic», or a fixed quality. */
sealed interface QualityChoice {
    data object Automatic : QualityChoice

    data class Fixed(val quality: SoloistQuality) : QualityChoice
}

/**
 * What the listener chose, separately for Wi-Fi and mobile data, as Spotify
 * does (Alessio, D4): lossless can be chosen anywhere, Bluetooth included.
 */
data class QualitySettings(
    val wifi: QualityChoice = QualityChoice.Automatic,
    val mobile: QualityChoice = QualityChoice.Automatic,
)

/**
 * The network as the quality cares about it. «Wi-Fi» is a network Android
 * does not meter: a metered Wi-Fi (a phone's hotspot) counts as mobile data,
 * as Android itself counts it.
 */
data class QualityNetwork(
    val metered: Boolean,
    val roaming: Boolean = false,
    /** Android's data saver limits this app (it matters only on a metered network). */
    val dataSaver: Boolean = false,
)

object SoloistQualityPolicy {

    /**
     * The quality Soloist should play at now.
     *
     * A fixed choice is kept as it is. «Automatic» is lossless on Wi-Fi and
     * very high on mobile data, as Spotify's own «Automatic» favours; normal
     * when roaming or with Android's data saver on (a fixed choice is the
     * listener's word and is not lowered).
     */
    fun effective(settings: QualitySettings, network: QualityNetwork): SoloistQuality {
        val mobile = network.metered || network.roaming
        return when (val choice = if (mobile) settings.mobile else settings.wifi) {
            is QualityChoice.Fixed -> choice.quality
            QualityChoice.Automatic -> when {
                network.roaming -> SoloistQuality.NORMAL
                mobile && network.dataSaver -> SoloistQuality.NORMAL
                mobile -> SoloistQuality.VERY_HIGH
                else -> SoloistQuality.LOSSLESS
            }
        }
    }
}

/**
 * Writes the quality and Soloist's own loudness normalisation into each
 * account's prefs (`data/settings/Users/<user>/prefs`), which Soloist reads
 * only when it starts: a change takes a new run.
 *
 * Soloist on Linux cannot tell a metered network from another, so both of its
 * levels get the one Fluidify chose for the network the phone is on.
 * Normalisation off is what keeps a lossless stream bit-perfect.
 */
object SoloistPrefs {
    const val BITRATE = "audio.play_bitrate_enumeration"
    const val BITRATE_NON_METERED = "audio.play_bitrate_non_metered_enumeration"
    const val NON_METERED_MIGRATED = "audio.play_bitrate_non_metered_migrated"
    const val NORMALIZE = "audio.normalize_v2"

    /** Rewrites every account's prefs; returns how many were found (0 before the first login). */
    fun write(home: File, quality: SoloistQuality, normalize: Boolean): Int {
        val users = File(home, "data/settings/Users")
        val files = users.listFiles().orEmpty().map { File(it, "prefs") }.filter { it.isFile }
        files.forEach { prefs -> prefs.writeText(rewrite(prefs.readText(), quality, normalize)) }
        return files.size
    }

    /** The prefs text [text] with Fluidify's four keys set and everything else kept, in order. */
    fun rewrite(text: String, quality: SoloistQuality, normalize: Boolean): String {
        val wanted = linkedMapOf(
            BITRATE to "${quality.level}",
            BITRATE_NON_METERED to "${quality.level}",
            NON_METERED_MIGRATED to "true",
            NORMALIZE to "$normalize",
        )
        val kept = text.lines().filter { it.isNotBlank() && it.substringBefore('=').trim() !in wanted.keys }
        return (kept + wanted.map { (k, v) -> "$k=$v" }).joinToString("\n", postfix = "\n")
    }

    /** The level written in [text], if any. */
    fun readLevel(text: String): Int? = text.lines()
        .firstOrNull { it.substringBefore('=').trim() == BITRATE }
        ?.substringAfter('=')?.trim()?.toIntOrNull()
}
