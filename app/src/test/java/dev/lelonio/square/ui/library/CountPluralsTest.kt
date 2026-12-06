package dev.lelonio.square.ui.library

import android.app.Application
import android.content.res.Configuration
import android.content.res.Resources
import dev.lelonio.square.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class CountPluralsTest {
    @Test fun listensHaveTheCorrectFormInAllEightLanguages() {
        val expected = mapOf(
            "en" to ("1 listen" to "2 listens"),
            "it" to ("1 ascolto" to "2 ascolti"),
            "de" to ("1 Wiedergabe" to "2 Wiedergaben"),
            "es" to ("1 escucha" to "2 escuchas"),
            "fr" to ("1 écoute" to "2 écoutes"),
            "hi" to ("1 बार सुना" to "2 बार सुना"),
            "pt-BR" to ("1 escuta" to "2 escutas"),
            "tr" to ("1 dinleme" to "2 dinleme"),
        )
        for ((language, forms) in expected) {
            val resources = resources(language)
            assertEquals(language, forms.first, resources.getQuantityString(R.plurals.listening_stats_plays_value, 1, "1"))
            assertEquals(language, forms.second, resources.getQuantityString(R.plurals.listening_stats_plays_value, 2, "2"))
        }
    }

    @Test fun relatedCountsUseTheQuantityOfTheNounTheyDescribe() {
        val it = resources("it")
        val fr = resources("fr")
        assertEquals("Ascolto", it.getQuantityString(R.plurals.listening_stats_plays, 1))
        assertEquals("Ascolti", it.getQuantityString(R.plurals.listening_stats_plays, 0))
        assertEquals("Minuto su questo dispositivo", it.getQuantityString(R.plurals.listening_stats_minutes_metric, 1))
        assertEquals("Minuti su questo dispositivo", it.getQuantityString(R.plurals.listening_stats_minutes_metric, 2))
        assertEquals("1 ascoltatore mensile", it.getQuantityString(R.plurals.monthly_listeners, 1, "1"))
        assertEquals("2 ascoltatori mensili", it.getQuantityString(R.plurals.monthly_listeners, 2, "2"))
        assertEquals("1 abonné", fr.getQuantityString(R.plurals.followers_count, 1, "1"))
        assertEquals("2 abonnés", fr.getQuantityString(R.plurals.followers_count, 2, "2"))
        assertEquals("0 di 1 brano caricato", it.getQuantityString(R.plurals.playlist_search_loaded_count, 1, 0, 1))
        assertEquals("1 di 2 brani caricati", it.getQuantityString(R.plurals.playlist_search_loaded_count, 2, 1, 2))
        assertEquals("0 di 1 scaricato", it.getQuantityString(R.plurals.wf_i09_download_count, 1, 0, 1))
        assertEquals("1 di 2 scaricati", it.getQuantityString(R.plurals.wf_i09_download_count, 2, 1, 2))
        assertEquals("1 non riuscito", it.getQuantityString(R.plurals.wf_i09_download_failed, 1, 1))
        assertEquals("2 non riusciti · riprova prevista", it.getQuantityString(R.plurals.wf_i09_retry_pending, 2, 2))
        assertEquals("1 brano", it.getQuantityString(R.plurals.release_song_count, 1, 1))
        assertEquals("1 artista", it.getQuantityString(R.plurals.artist_count, 1, 1))
        assertEquals("1 giorno", it.getQuantityString(R.plurals.soloist_days, 1, 1))
    }

    private fun resources(language: String): Resources {
        val app = RuntimeEnvironment.getApplication()
        val config = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
        return app.createConfigurationContext(config).resources
    }
}
