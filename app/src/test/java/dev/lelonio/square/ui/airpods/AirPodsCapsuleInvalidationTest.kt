package dev.lelonio.square.ui.airpods

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AirPodsCapsuleInvalidationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun volumeAndDiagnosticsSkipTheTitleAndCapsuleButChargeAndPermissionStillReachThem() {
        val source = mutableStateOf(uiFixture())
        val binding = AirPodsUiBinding(source, {}, {})
        val titles = mutableListOf<Pair<Boolean, Boolean>>()
        val readings = mutableListOf<Int?>()
        val live = mutableListOf<Boolean?>()
        compose.setContent {
            androidx.compose.runtime.key("titles") {
                val visible = binding.homeVisible to binding.playerVisible
                SideEffect { titles += visible }
            }
            androidx.compose.runtime.key("capsule") {
                val reading = binding.capsule.reading
                SideEffect { readings += reading?.percent; live += reading?.live }
            }
        }
        repeat(20) { i ->
            compose.runOnIdle { source.value = source.value.copy(localVolumePercent = i, diagnostics = listOf("$i")) }
        }
        compose.runOnIdle {
            assertEquals(listOf(true to true), titles)
            assertEquals(listOf(80), readings)
            source.value = source.value.copy(nowMs = 301_000)
        }
        compose.runOnIdle {
            // The same percentage, now marked as not updated: that must reach the capsule too.
            assertEquals(listOf(80, 80), readings)
            assertEquals(listOf(true, false), live)
            source.value = source.value.copy(bluetoothGranted = false)
        }
        compose.runOnIdle {
            assertEquals(false to false, titles.last())
            assertEquals(false, binding.capsule.homeVisible)
        }
    }
}
