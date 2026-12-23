package dev.lelonio.square.ui.player

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.data.RemoteDevice
import dev.lelonio.square.ui.MainViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class ConnectRefreshTest {
    @get:Rule val compose = createComposeRule()

    private fun failedRefreshKeepsClusterSelectable(message: String) {
        val speaker = MainViewModel.SpotifyDevice(
            id = "cluster-speaker", name = "Salotto", type = "Speaker",
            isActive = false, volume = -1, isThisPhone = false,
        )
        val state = mutableStateOf(MainViewModel.DevicesState(devices = listOf(speaker)))
        var selected: String? = null
        compose.setContent {
            MaterialTheme { DeviceList(state.value, onSelect = { selected = it }, onRefresh = {}) }
        }
        // No further cluster emission follows the fallback failure.
        compose.runOnIdle {
            state.value = runConnectRefreshFailure(state.value.copy(loading = true), message)
        }
        compose.onNodeWithText(message).assertIsDisplayed()
        compose.onNodeWithText("Salotto").performClick()
        compose.runOnIdle {
            assertEquals("cluster-speaker", selected)
            assertEquals(listOf(speaker), state.value.devices)
            assertFalse(state.value.loading)
        }
    }

    private fun remote(id: String) = RemoteDevice(id = id, name = "Salotto", type = "Speaker", active = false, volume = -1, isThisPhone = false)

    /** CA-7: without a key the engine's list was there, and a red line over it asked for the key. */
    @Test fun withoutAKeyTheEngineRefreshesTheListAndNothingIsAskedFor() = runTest {
        val cluster = MutableStateFlow(listOf(remote("a")))
        val state = MutableStateFlow(MainViewModel.DevicesState(open = true, error = "from before").withCluster(cluster.value))
        refreshFromEngine(state, cluster, failure = "not asked") { cluster.value = listOf(remote("a"), remote("b")); true }
        assertEquals(listOf("a", "b"), state.value.devices.map { it.id })
        assertNull(state.value.error)
        assertFalse(state.value.loading)
        assertTrue(state.value.open)
        // The same picture again is no news: the list stays, and nothing waits for an answer that does not come.
        refreshFromEngine(state, cluster, failure = "not asked") { true }
        assertEquals(2, state.value.devices.size)
        assertNull(state.value.error)
        // With no connection there is nobody to ask: the list stays, and it is said (D-8). The next one takes it away.
        refreshFromEngine(state, cluster, failure = "not asked") { false }
        assertEquals(2, state.value.devices.size)
        assertEquals("not asked", state.value.error)
        assertFalse(state.value.loading)
        refreshFromEngine(state, cluster, failure = "not asked") { true }
        assertNull(state.value.error)
        assertFalse(state.value.loading)
    }

    @Test fun theFirstListIsWaitedForAndNotForEver() = runTest {
        val cluster = MutableStateFlow(emptyList<RemoteDevice>())
        val state = MutableStateFlow(MainViewModel.DevicesState())
        val asked = launch { refreshFromEngine(state, cluster, failure = "not asked") { true } }
        runCurrent()
        assertTrue(state.value.loading)
        cluster.value = listOf(remote("a"))
        asked.join()
        assertEquals(listOf("a"), state.value.devices.map { it.id })

        cluster.value = emptyList()
        state.value = MainViewModel.DevicesState()
        refreshFromEngine(state, cluster, failure = "not asked") { true }
        assertFalse(state.value.loading)
        assertNull(state.value.error)
    }

    @Test fun httpFailureRetainsClusterSelectionWithoutFreshCluster() =
        failedRefreshKeepsClusterSelectable("HTTP 503")

    @Test fun emptyListShowsTheFailureInsteadOfAnEmptySuccess() {
        val state = runConnectRefreshFailure(MainViewModel.DevicesState(loading = true), "HTTP 503")
        compose.setContent { MaterialTheme { DeviceList(state, {}, {}) } }
        compose.onNodeWithText("HTTP 503").assertIsDisplayed()
        compose.runOnIdle { assertTrue(state.devices.isEmpty()); assertFalse(state.loading) }
    }
}
