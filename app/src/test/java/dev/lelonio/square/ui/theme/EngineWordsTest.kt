// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.theme

import android.app.Application
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateRelease
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateUiState
import dev.lelonio.square.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The update card's failures in the app's language (review of 15/12): a failed check and
 * EngineHttp's own download failures used to reach the reader in the engine's Italian.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "de-rDE")
class EngineWordsTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources
    private val release = FluidUpdateRelease("4.0")

    @Test
    fun aFailedCheckSpeaksTheAppsLanguage() {
        val failed = FluidUpdateUiState.CheckFailed("Richiesta non riuscita (503).").withAppWords(resources)
        assertEquals(
            resources.getString(R.string.component_update_check_detail),
            (failed as FluidUpdateUiState.CheckFailed).message,
        )
    }

    @Test
    fun aFailedCheckWithoutWordsStaysWithout() {
        val failed = FluidUpdateUiState.CheckFailed(null).withAppWords(resources)
        assertNull((failed as FluidUpdateUiState.CheckFailed).message)
    }

    @Test
    fun theDownloadsHttpFailuresSpeakTheAppsLanguage() {
        val expected = resources.getString(R.string.component_update_download_error)
        listOf(
            "Richiesta non riuscita (404).",
            "Risposta troppo grande.",
            "File incompleto: 10 byte invece di 20.",
            "Impossibile finalizzare il file scaricato.",
        ).forEach { engine ->
            val failed = FluidUpdateUiState.Failed(release, engine).withAppWords(resources)
            assertEquals(engine, expected, (failed as FluidUpdateUiState.Failed).message)
        }
    }

    @Test
    fun androidsOwnDetailIsKept() {
        val failed = FluidUpdateUiState.Failed(release, "INSTALL_FAILED_XYZ").withAppWords(resources)
        assertEquals("INSTALL_FAILED_XYZ", (failed as FluidUpdateUiState.Failed).message)
    }

    @Test
    fun italianSaysOtherActivitiesInThePlural() {
        val italian = ApplicationProvider.getApplicationContext<Application>().createConfigurationContext(
            Configuration(resources.configuration).apply { setLocale(Locale.ITALIAN) },
        ).resources
        assertEquals("e 1 altra attività", italian.getQuantityString(R.plurals.component_activity_others, 1, 1))
        assertEquals("e 2 altre attività", italian.getQuantityString(R.plurals.component_activity_others, 2, 2))
    }
}
