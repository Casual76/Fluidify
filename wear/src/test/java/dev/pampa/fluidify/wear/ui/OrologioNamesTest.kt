package dev.pampa.fluidify.wear.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.test.core.app.ApplicationProvider
import androidx.wear.compose.material3.MaterialTheme
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The names of rows and switches, in every language, on a 192 dp watch with text at 130 %: at most
 * two lines, and no word wider than the column, which would be broken in the middle (G3b-12). A
 * new name, or a new translation, that does not fit fails here.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class OrologioNamesTest(private val language: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun all() = listOf("en", "it", "de", "es", "fr", "hi", "pt", "tr").map { arrayOf<Any>(it) }

        /** 192 dp less Wear's two margins; then a row's 40 dp picture, or a switch's mark, with its gap. */
        private const val ROW_DP = 122
        private const val SWITCH_DP = 118
    }

    @get:Rule(order = 0) val device = object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers("$language-w192dp-h192dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
            RuntimeEnvironment.setFontScale(1.3f)
        }
    }
    @get:Rule(order = 1) val compose = createComposeRule()

    private val rows = listOf(
        R.string.orologio_name_audio_output, R.string.volume, R.string.orologio_name_sleep_timer, R.string.repeat,
        R.string.orologio_name_now_bar, R.string.orologio_name_downloads, R.string.orologio_name_watch_account,
        R.string.orologio_name_update, R.string.orologio_name_check_updates, R.string.update_channel,
        R.string.orologio_name_auto_update, R.string.about, R.string.orologio_name_queue, R.string.orologio_add_to_queue,
        R.string.orologio_name_add_to_playlist, R.string.orologio_name_radio, R.string.go_to_artist, R.string.go_to_album,
        R.string.orologio_battery_airpods, R.string.orologio_name_storage, R.string.orologio_name_download_quality,
        R.string.on_the_phone, R.string.playlists, R.string.albums, R.string.artists, R.string.orologio_name_recent,
        R.string.orologio_name_watch_speaker, R.string.connect_headphones, R.string.orologio_name_not_updated, R.string.retry,
    )
    private val switches = listOf(
        R.string.orologio_name_shuffle, R.string.orologio_name_audio_light_title, R.string.orologio_name_watch_speaker,
        R.string.orologio_name_headphone_prompt, R.string.mobile_data, R.string.orologio_name_auto_update, R.string.bluetooth_first,
    )

    @Test fun everyNameFitsTheSmallestWatchAtLargeText() {
        val app = ApplicationProvider.getApplicationContext<WearApp>()
        val tooBig = mutableListOf<String>()
        compose.setContent {
            WatchFrame {
                val measurer = rememberTextMeasurer()
                val style = MaterialTheme.typography.titleMedium
                fun check(id: Int, widthDp: Int) {
                    val name = app.getString(id)
                    val width = widthDp * 2
                    val word = name.split(' ', '-').maxBy { measurer.measure(it, style, softWrap = false).size.width }
                    val wide = measurer.measure(word, style, softWrap = false).size.width
                    val lines = measurer.measure(name, style, constraints = Constraints(maxWidth = width)).lineCount
                    if (wide > width || lines > 2) tooBig += "«$name»: $lines lines, «$word» ${wide / 2} of $widthDp dp"
                }
                rows.forEach { check(it, ROW_DP) }
                switches.forEach { check(it, SWITCH_DP) }
            }
        }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), tooBig.distinct())
    }
}
