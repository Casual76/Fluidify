package dev.pampa.fluidify.wear.ui

import android.app.Activity
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.link.FakePhone
import dev.pampa.fluidify.wear.link.PhoneVersion
import dev.pampa.fluidify.wear.protocol.LibrarySection
import dev.pampa.fluidify.wear.screenshots.FakeControls
import dev.pampa.fluidify.wear.screenshots.Watch44
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.screenshots.sampleSnapshot
import dev.pampa.fluidify.wear.ui.browse.AddToPlaylistScreen
import dev.pampa.fluidify.wear.ui.browse.ContextScreen
import dev.pampa.fluidify.wear.ui.browse.HomeScreen
import dev.pampa.fluidify.wear.ui.browse.SearchScreen
import dev.pampa.fluidify.wear.ui.browse.SectionScreen
import dev.pampa.fluidify.wear.ui.sheets.OutputScreen
import dev.pampa.fluidify.wear.ui.sheets.QueueScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The words on the screens when the phone is a 2.0.1 that has no account to answer for: its own protocol says so. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "it-$Watch44")
class OrologioTelefonoVecchioTest {
    @get:Rule val compose = createComposeRule()
    private val app: WearApp get() = ApplicationProvider.getApplicationContext()
    private var screen by mutableStateOf<(@Composable () -> Unit)?>(null)

    /** The keyboard, closed with a word written. */
    private val writes = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                val written = Intent()
                RemoteInput.addResultsToIntent(arrayOf(RemoteInput.Builder("query").build()), written, Bundle().apply { putCharSequence("query", "corsa") })
                dispatchResult(requestCode, Activity.RESULT_OK, written)
            }
        }
    }
    private val asksThePhone: Map<String, @Composable () -> Unit> = mapOf(
        "Home" to { HomeScreen(app, load = true, onSearch = {}, onLibrary = {}, onOpen = { _, _ -> }) },
        "Libreria" to { SectionScreen(app, LibrarySection.PLAYLISTS, "Le mie", onOpen = { _, _ -> }, onPlayTrack = {}) },
        "Raccolta" to { ContextScreen(app, "spotify:playlist:a", "Notturni", onPlaying = {}) },
        "Aggiungi a playlist" to { AddToPlaylistScreen(app, "spotify:track:1", "Correnti", onDone = {}) },
        "Cerca" to { CompositionLocalProvider(LocalActivityResultRegistryOwner provides writes) {
            SearchScreen(app, onOpen = { _, _ -> }, onPlaying = {})
        } },
        "Coda" to { QueueScreen(FakeControls(sampleSnapshot()), app.art, load = { app.library.queue() }, onPlayed = {}) },
        "Uscita audio" to { OutputScreen(FakeControls(sampleSnapshot()), load = { app.library.devices() }, onChosen = {}) },
    )

    /** Opens each screen, and gives it to [check] once the words expected of it are there. */
    private fun everyScreen(words: (String) -> Int, never: List<Int>) {
        compose.setContent { screen?.let { shown -> WatchFrame { shown() } } }
        for ((name, content) in asksThePhone) {
            compose.runOnIdle { screen = null }
            compose.waitForIdle()
            compose.runOnIdle { screen = content }
            compose.waitForIdle()
            val expected = app.getString(words(name))
            // An old phone is greeted, and given a moment.
            compose.waitUntil(15_000) { compose.onAllNodesWithText(app.getString(R.string.loading)).fetchSemanticsNodes().isEmpty() }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(expected))
            assertEquals(name, 1, compose.onAllNodesWithText(expected).fetchSemanticsNodes().size)
            for (other in never) assertTrue("$name: ${app.getString(other)}",
                compose.onAllNodesWithText(app.getString(other)).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test fun everyScreenThatAsksAnOldPhoneSaysToUpdateIt() {
        assertEquals("Aggiorna Fluidify sul telefono", app.getString(R.string.phone_outdated))
        val phone = FakePhone(PhoneVersion.V201, null).also { it.link = app.link }
        phone.hello(); phone.publish(); phone.deliver()
        everyScreen({ R.string.phone_outdated },
            never = listOf(R.string.phone_unreachable, R.string.couldnt_load, R.string.engine_needs_phone))
    }

    /** The lists of a 2.0.1 switched off while it wrote them: not "watch almost full", and not "nothing yet". */
    @Test fun theDownloadsPageSaysThatTheOldListsAreLostAndTheSongsAreNot() {
        java.io.File(app.filesDir, "librespot/reusable/credentials.json").apply { parentFile!!.mkdirs() }
            .writeText("""{"auth_type":1,"username":"alba","auth_data":"AQID"}""")
        java.io.File(app.filesDir, "downloads/owners.json").apply { parentFile!!.mkdirs(); writeText("[{") }
        compose.setContent { WatchFrame { dev.pampa.fluidify.wear.ui.browse.WatchDownloadsScreen(app.downloads, app.art, onOpen = { _, _ -> }) } }
        compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(app.getString(R.string.watch_downloads_lists_lost)))
        for (other in listOf(R.string.watch_downloads_empty, R.string.paused_storage, R.string.watch_downloads_legacy_assign))
            assertTrue(app.getString(other), compose.onAllNodesWithText(app.getString(other), ignoreCase = true).fetchSemanticsNodes().isEmpty())
    }

    /** With no account either, but not old: its own words, as before. */
    @Test fun aPhoneOfThisVersionIsNeverToldToUpdate() {
        val phone = FakePhone(PhoneVersion.V3, null).also { it.link = app.link }
        phone.hello(); phone.publish(); phone.deliver()
        val asked = setOf("Cerca", "Coda", "Uscita audio")
        everyScreen({ if (it in asked) R.string.couldnt_load else R.string.engine_needs_phone }, never = listOf(R.string.phone_outdated))
    }
}
