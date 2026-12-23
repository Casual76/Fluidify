// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onFirst
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File

/** What is on screen, pixel by pixel: for what only a picture can tell. */
internal object PictureOf {
    @OptIn(ExperimentalRoborazziApi::class)
    fun root(compose: ComposeContentTestRule): Bitmap {
        val file = File("build/picture-of.png").apply { parentFile?.mkdirs(); delete() }
        compose.onAllNodes(isRoot()).onFirst().captureRoboImage(file.path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
        return requireNotNull(BitmapFactory.decodeFile(file.path)) { "no picture" }
    }
}
