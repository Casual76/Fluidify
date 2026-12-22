// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioManager
import dev.lelonio.square.airpods.runtime.AirPodsMediaGesture
import dev.lelonio.square.airpods.runtime.automation.MediaAction
import dev.lelonio.square.airpods.runtime.automation.MediaTarget
import dev.lelonio.square.airpods.runtime.storage.PairAddress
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
    /** B-5: Android counts our output too, even left on by a player in pause, without saying it is ours. */
    @Test fun ourOwnOutputNeverCountsAsAnotherApp() {
        val app: Application = RuntimeEnvironment.getApplication()
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        var on = true
        val environment = AndroidMediaEnvironment(app, object : LocalAirPodsMediaBridge {
            override fun read(pair: PairAddress): MediaCandidate? = null
            override fun outputOn() = on
            override fun observe(changed: () -> Unit) = java.io.Closeable {}
            override fun execute(target: MediaTarget, action: MediaAction, value: Int?, effectId: Long?) = false
            override fun gesture(target: MediaTarget, action: AirPodsMediaGesture) = false
        })
        fun media(count: Int) = audio.setActivePlaybackConfigurationsFor(List(count) {
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build() })
        audio.setIsMusicActive(true)
        media(1); assertEquals("only ours", false, environment.otherMediaPlaying())
        media(2); assertEquals("ours and another", true, environment.otherMediaPlaying())
        on = false
        media(1); assertEquals("ours is off", true, environment.otherMediaPlaying())
    }
}
