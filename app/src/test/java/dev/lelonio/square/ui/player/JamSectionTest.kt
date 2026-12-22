// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.SpotifyJam
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.ui.theme.SquareTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Jam under the devices, with a made-up session: what its last button does in every stage it is shown in (B-3). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w412dp-h915dp-mdpi", shadows = [SignedInApp::class])
class JamSectionTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val asked = mutableListOf<String>()
    private val deviceCheck = SpotifyJam.confirmedDevice

    private fun session(id: String, mine: Boolean) = """{"session_id":"$id","join_session_token":"AbCdEf123456",
        "session_owner_id":"u1","is_session_owner":$mine,"session_members":[{"id":"u1","display_name":"A"},{"id":"u2","display_name":"B"}]}"""

    private fun answer(body: String?) {
        SpotifyJam.transport = SpotifyJam.Transport { _, _, label, method, _, _ -> asked += "$label $method"; body }
    }

    @Before fun setup() = runBlocking {
        SignedInApp.account = AccountLocalDataFixture().also { it.connect() }
        SpotifyJam.reset()
        SpotifyJam.confirmedDevice = { true }
    }

    @After fun tearDown() {
        SpotifyJam.reset()
        SpotifyJam.transport = null
        SpotifyJam.confirmedDevice = deviceCheck
        SoloistFront.active.value = false
    }

    private fun jam(id: String = "s1", mine: Boolean = true) = runBlocking {
        answer(session(id, mine))
        check(SpotifyJam.join(SignedInApp.account.accounts, "AbCdEf123456", "device-1"))
        asked.clear()
    }

    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val host = rememberFluidGlassModalHostState()
                CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(),
                    LocalFluidGlassModalHostState provides host, LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    Box(Modifier.requiredSize(412.dp, 915.dp)) {
                        JamSection()
                        FluidGlassModalHost(state = host, backdrop = LocalGlassBackdrop.current)
                    }
                }
            }
        }
        pass()
    }

    private fun pass() = repeat(12) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle() }
    private fun endings(): SemanticsNodeInteractionCollection =
        compose.onAllNodes(hasText(context.getString(R.string.jam_end)) and hasClickAction())
    private fun question() = compose.onNodeWithText(context.getString(R.string.lettore_jam_end_message))

    @Test fun aJamIsEndedWithTheMusicGoneFromSoloistToo() {
        jam()
        show()
        compose.onNodeWithText(context.getString(R.string.jam_no_soloist)).assertExists()
        endings().onLast().performClick()
        pass()
        question().assertExists()
        assertEquals("nothing asked before the answer", emptyList<String>(), asked.filter { it.startsWith("end") })
        answer("")
        endings().onLast().performClick()
        pass()
        assertEquals(listOf("end DELETE"), asked.filter { it.startsWith("end") })
        assertNull(SpotifyJam.session.value)
        question().assertDoesNotExist()
    }

    @Test fun aQuestionLeftOpenIsNotAskedOfTheNextJam() {
        jam()
        SoloistFront.active.value = true
        show()
        endings().onLast().performClick()
        pass()
        question().assertExists()
        // Ended by somebody else; then another begins.
        jam("s2")
        pass()
        question().assertDoesNotExist()
        endings().onLast().performClick()
        pass()
        question().assertExists()
    }
}
