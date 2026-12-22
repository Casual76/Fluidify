// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class OtherMediaPlayingTest {
    @Test fun onlyAnActiveMediaPlayerCounts() {
        val app: Application = RuntimeEnvironment.getApplication()
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        val environment = AndroidMediaEnvironment(app)
        fun playing(active: Boolean, vararg usages: Int): Boolean {
            audio.setIsMusicActive(active)
            audio.setActivePlaybackConfigurationsFor(usages.map { AudioAttributes.Builder().setUsage(it).build() })
            return environment.otherMediaPlaying()
        }
        assertEquals(false, playing(false))
        assertEquals(true, playing(true, AudioAttributes.USAGE_MEDIA))
        assertEquals(true, playing(true, AudioAttributes.USAGE_ASSISTANCE_SONIFICATION, AudioAttributes.USAGE_GAME))
        assertEquals("keyboard and system sounds", false, playing(true, AudioAttributes.USAGE_ASSISTANCE_SONIFICATION))
        assertEquals("a player that has just stopped", false, playing(true))
        assertEquals(false, playing(false, AudioAttributes.USAGE_MEDIA))
    }
}
