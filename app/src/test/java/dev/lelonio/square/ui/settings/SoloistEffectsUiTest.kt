// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.R
import dev.lelonio.square.data.CrossfadeStore
import dev.lelonio.square.data.EffectQuality
import dev.lelonio.square.data.EffectQualityStore
import dev.lelonio.square.playback.AudioEffects
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w440dp-h1000dp-mdpi")
class SoloistEffectsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun onlyThePlayerInFrontHidesEffectsAndTheSameChoicesReturnOnFallback() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fade = CrossfadeStore(app).apply { set(9) }
        val quality = EffectQualityStore(app).apply { set(EffectQuality.Light) }
        AudioEffects.load(app)
        AudioEffects.rememberSpeedAndPitch(0.9f, 1.1f)
        AudioEffects.setReverb(0.3f)
        AudioEffects.setKaraoke(0.6f)
        val explanation = app.getString(R.string.soloist_effects_off)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                Column {
                    CrossfadeSection(fade, soloistOn = true)
                    EffectQualitySection(quality)
                }
            }
        }

        fun checkChoices() {
            compose.onNodeWithText("9 seconds").assertIsSelected()
            compose.onNodeWithText("Light").assertIsSelected()
            compose.onNodeWithText(explanation).assertDoesNotExist()
        }
        checkChoices()
        try {
            compose.runOnIdle { SoloistFront.active.value = true }
            compose.onNodeWithText("9 seconds").assertDoesNotExist()
            compose.onNodeWithText("Light").assertDoesNotExist()
            compose.onNodeWithText(explanation).assertExists()
            assertEquals(9, CrossfadeStore(app).seconds.value)
            assertEquals(EffectQuality.Light, EffectQualityStore(app).quality.value)
        } finally {
            compose.runOnIdle { SoloistFront.active.value = false }
        }
        checkChoices()
        assertEquals(0.9f, AudioEffects.speed.value)
        assertEquals(1.1f, AudioEffects.pitch.value)
        assertEquals(0.3f, AudioEffects.reverb.value)
        assertEquals(0.6f, AudioEffects.karaoke.value)
    }
}
