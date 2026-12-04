package dev.lelonio.square

import androidx.compose.ui.test.SemanticsNodeInteraction
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File

/**
 * Renders into a PNG that the test itself reads back.
 *
 * A plain `captureRoboImage` does nothing unless Roborazzi was asked to record
 * (`recordRoborazziDebug` or `-Proborazzi.test.record=true`), so in an ordinary test run a test
 * that reads its own capture found no file at all. This one records either way, and only under
 * `build/`: the committed reference images still change only when recording is asked for.
 */
fun SemanticsNodeInteraction.captureForPixels(path: String) {
    require(File(path).invariantSeparatorsPath.startsWith("build/")) { "Pixel captures stay in build/: $path" }
    captureRoboImage(path, RoborazziOptions(taskType = RoborazziTaskType.Record))
}
