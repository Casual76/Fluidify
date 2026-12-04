package dev.pampa.fluidify.wear.playback

import android.content.res.Configuration
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.ui.common.ErrorMessages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * C18 on the watch (Alessio, 4/12): when the watch plays by itself and Spotify
 * refuses the songs, it says so as the phone does, once for a run of refusals
 * (the player decides that, see LibrespotPlayer.onKeyRefused). The second notice
 * is for an account Spotify refuses whatever is tried.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class C18WatchNoticeTest {

    @Test fun theTwoRefusalsHaveTheirOwnCodesAndWords() {
        assertEquals(ActivePlayback.KEY_REFUSED, ActivePlayback.keyRefusal(accountWide = false))
        assertEquals(ActivePlayback.KEY_REFUSED_ACCOUNT, ActivePlayback.keyRefusal(accountWide = true))
        assertEquals(R.string.key_refused, ErrorMessages.textFor(ActivePlayback.KEY_REFUSED))
        assertEquals(R.string.key_refused_account, ErrorMessages.textFor(ActivePlayback.KEY_REFUSED_ACCOUNT))
    }

    @Test fun theyAreSaidInEveryLanguageOfTheWatch() {
        val base = RuntimeEnvironment.getApplication()
        val english = base.getString(R.string.key_refused)
        for (language in listOf("it", "de", "es", "fr", "hi", "pt", "tr")) {
            val config = Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
            val local = base.createConfigurationContext(config)
            for (id in listOf(R.string.key_refused, R.string.key_refused_account)) {
                val text = local.getString(id)
                assertTrue("$language: $text", text.contains("Spotify"))
            }
            assertNotEquals("$language is translated", english, local.getString(R.string.key_refused))
        }
    }
}
