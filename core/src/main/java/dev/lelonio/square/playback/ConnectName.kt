package dev.lelonio.square.playback

import android.content.Context
import android.os.Build

/** The hardware model shown to every client of the account. */
object ConnectName {
    const val MAX_LENGTH = 64
    private val controls = Regex("[\\p{Cntrl}]")
    private val characters = Regex("\\X")

    fun of(
        model: String?,
        testBuild: Boolean,
        fallback: String = "Android",
        playerLabel: String? = null,
    ): String {
        val app = if (testBuild) " (Fluidify prova)" else " (Fluidify)"
        val suffix = playerLabel?.let { " · $it$app" } ?: app
        val cleanModel = model?.replace(controls, "")?.trim().orEmpty()
        val name = SamsungGalaxyModels.nameOf(cleanModel).ifEmpty { fallback }
        val end = characters.findAll(name).takeWhile { it.range.last < MAX_LENGTH - suffix.length }
            .lastOrNull()?.range?.last?.plus(1) ?: 0
        return name.substring(0, end).trimEnd().ifEmpty { fallback } + suffix
    }

    fun of(context: Context, fallback: String = "Android"): String =
        of(Build.MODEL, isTestBuild(context.packageName), fallback)

    fun isTestBuild(packageName: String): Boolean = packageName.endsWith(".e4")
}
