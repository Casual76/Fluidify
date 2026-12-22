// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.addFriendFailure
import dev.lelonio.square.ui.theme.SquareTheme
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F-16, F-22, F-32: the words for a device, a Jam that cannot be started and a friend that could not be added. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w360dp-h800dp-mdpi")
class DeviceAndJamWordsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aDeviceIsNamedInTheListenersWordsHoweverItIsSpelt() {
        // The engine's spelling, and the Web API's.
        assertEquals(R.string.device_kind_tv, deviceKindName("CAST_VIDEO"))
        assertEquals(R.string.device_kind_tv, deviceKindName("CastVideo"))
        assertEquals(R.string.device_kind_tv, deviceKindName("STB"))
        assertEquals("the same picture as a television", iconFor("TV").name, iconFor("STB").name)
        assertEquals(R.string.device_kind_speaker, deviceKindName("AVR"))
        assertEquals(R.string.device_kind_speaker, deviceKindName("AUDIO_DONGLE"))
        assertEquals(R.string.device_kind_phone, deviceKindName("Smartphone"))
        assertEquals(R.string.device_kind_console, deviceKindName("GAME_CONSOLE"))
        assertEquals(R.string.device_kind_other, deviceKindName("UNKNOWN_SPOTIFY"))
    }

    @Test fun withoutSoloistTheJamSaysWhatItNeedsWhereTheBuildHasIt() {
        val inBuild = mutableStateOf(true)
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) { Column { JamSection(soloistInBuild = inBuild.value) } }
        }
        val needs = RuntimeEnvironment.getApplication().getString(R.string.jam_no_soloist)
        compose.onNodeWithText(needs).assertIsDisplayed()
        compose.runOnIdle { inBuild.value = false }
        compose.onNodeWithText(needs).assertDoesNotExist()
    }

    @Test fun onlyAProfileThatIsNotThereIsTheLinksFault() {
        fun http(code: Int) = retrofit2.HttpException(retrofit2.Response.error<Unit>(code, "".toResponseBody()))
        assertEquals(MainViewModel.AddFriend.FAILED, addFriendFailure(http(404)))
        assertEquals(MainViewModel.AddFriend.ERROR, addFriendFailure(http(503)))
        assertEquals(MainViewModel.AddFriend.ERROR, addFriendFailure(java.io.IOException("no network")))
        assertNotEquals(RuntimeEnvironment.getApplication().getString(R.string.add_friend_failed),
            RuntimeEnvironment.getApplication().getString(R.string.add_friend_error))
    }
}
