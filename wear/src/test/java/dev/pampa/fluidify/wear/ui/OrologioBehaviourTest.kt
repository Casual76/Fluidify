package dev.pampa.fluidify.wear.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.wear.theme.liftForBlack
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority
import dev.pampa.fluidify.wear.link.AirPodsBatteryReceipt
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.link.PhoneLink
import dev.pampa.fluidify.wear.protocol.AccountState
import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.Hello
import dev.pampa.fluidify.wear.protocol.LibraryItem
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.pampa.fluidify.wear.protocol.PhoneSettings
import dev.pampa.fluidify.wear.protocol.Role
import dev.pampa.fluidify.wear.protocol.WearCodec
import dev.pampa.fluidify.wear.screenshots.FakeControls
import dev.pampa.fluidify.wear.screenshots.Watch44
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.screenshots.SampleArtKey
import dev.pampa.fluidify.wear.screenshots.sampleSnapshot
import dev.pampa.fluidify.wear.screenshots.storeSampleCover
import dev.pampa.fluidify.wear.system.CoverImages
import dev.pampa.fluidify.wear.system.fluidifyTileColors
import dev.pampa.fluidify.wear.ui.browse.ContextScreen
import dev.pampa.fluidify.wear.ui.browse.WatchDownloadsScreen
import dev.pampa.fluidify.wear.ui.common.LocalAddToQueue
import dev.pampa.fluidify.wear.ui.common.NoticeSink
import dev.pampa.fluidify.wear.ui.common.rememberAddToQueue
import dev.pampa.fluidify.wear.ui.more.MoreScreen
import dev.pampa.fluidify.wear.ui.player.AirPodsBatteryContent
import dev.pampa.fluidify.wear.ui.player.AirPodsBatteryModel
import dev.pampa.fluidify.wear.ui.sheets.EssentialsScreen
import dev.pampa.fluidify.wear.ui.theme.FluidifyWearBrand
import dev.pampa.fluidify.wear.update.AutoUpdatePrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** What the watch does since the corrections of 21/12/2026, where the old code had nothing to test. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "it-$Watch44")
class OrologioBehaviourTest {
    @get:Rule val compose = createComposeRule()

    private val app: WearApp get() = ApplicationProvider.getApplicationContext()
    private fun text(id: Int) = app.getString(id)
    private fun show(content: @Composable () -> Unit) = compose.setContent { WatchFrame { content() } }

    private fun scrollTo(id: Int) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text(id)))
    }

    @Before fun setUp() {
        app.getSharedPreferences(PhoneLink.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("watch_update", Context.MODE_PRIVATE).edit().clear().commit()
    }

    // --- Add to queue -------------------------------------------------------------------

    private val said = mutableListOf<String>()

    @Composable private fun WithQueue(controls: FakeControls, content: @Composable () -> Unit) {
        val add = rememberAddToQueue(controls, androidx.compose.runtime.remember { NoticeSink { message, _ -> said += message } })
        CompositionLocalProvider(LocalAddToQueue provides add, content = content)
    }

    private fun addFromTheOptions(controls: FakeControls) {
        show {
            WithQueue(controls) {
                EssentialsScreen(controls, onQueue = {}, onSleep = {}, onOpenContext = { _, _ -> }, onRadio = {})
            }
        }
        scrollTo(R.string.orologio_add_to_queue)
        compose.onNodeWithText("Aggiungi alla coda").performClick()
        compose.waitForIdle()
    }

    @Test fun theOptionsAddTheSongToTheQueueAndSayIt() {
        val controls = FakeControls(sampleSnapshot())
        addFromTheOptions(controls)
        assertEquals(listOf(sampleSnapshot().track!!.uri), controls.queued)
        assertEquals(listOf("In coda: Notturno sul lago"), said)
    }

    @Test fun twoSongsInARowAreTwoNotices() {
        val controls = FakeControls(sampleSnapshot())
        val window = dev.pampa.fluidify.wear.ui.common.NoticeWindow(2_600)
        lateinit var add: (String, String) -> Unit
        show {
            add = rememberAddToQueue(controls, androidx.compose.runtime.remember {
                NoticeSink { message, _ -> if (window.accept(message, 1_000)) said += message }
            })
        }
        compose.runOnIdle { add("spotify:track:1", "Correnti"); add("spotify:track:2", "Un titolo molto lungo che non sta in tre righe") }
        compose.waitForIdle()
        assertEquals(listOf("In coda: Correnti", "In coda: Un titolo molto lungo che n\u2026"), said)
    }

    @Test fun aSongThePhoneDidNotTakeIsNotSaidToBeAdded() {
        addFromTheOptions(FakeControls(sampleSnapshot()).apply { takesQueue = false })
        assertTrue(said.isEmpty())
    }

    @Test fun anEpisodeHasNoQueueRow() {
        val snapshot = sampleSnapshot().let { it.copy(track = it.track!!.copy(uri = "spotify:episode:1")) }
        val controls = FakeControls(snapshot)
        show { WithQueue(controls) { EssentialsScreen(controls, onQueue = {}, onSleep = {}, onOpenContext = { _, _ -> }, onRadio = {}) } }
        compose.onNodeWithText(text(R.string.orologio_name_queue)).assertIsDisplayed()
        compose.onNodeWithText("Aggiungi alla coda").assertDoesNotExist()
    }

    @Test fun aRowsLongPressAddsItsSongAndTalkBackHasItByName() {
        val controls = FakeControls(sampleSnapshot())
        openContext(controls)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Correnti"))
        val row = compose.onNodeWithText("Correnti").fetchSemanticsNode()
        compose.runOnIdle {
            row.config[SemanticsActions.CustomActions].single { it.label == "Aggiungi alla coda" }.action()
        }
        compose.waitForIdle()
        assertEquals(listOf("spotify:track:2"), controls.queued)
        assertEquals(listOf("In coda: Correnti"), said)
        assertTrue(row.config.contains(SemanticsActions.OnLongClick))
    }

    // --- G3-04: what is on the watch is not deleted without asking ----------------------

    private val list = "spotify:playlist:a"
    private val track = "spotify:track:5sWHDYs0csV6RS48xBl0tH"

    private fun openContext(controls: FakeControls = FakeControls(sampleSnapshot())) {
        app.link.accountSessions.accept(AccountState(true, "synthetic-preview", System.currentTimeMillis(), "synthetic-session",
            WatchDownloadAuthority.namespace("synthetic-preview")))
        app.library.seed(contexts = listOf(ContextPage(list, "Notturni", tracks = listOf(
            LibraryItem("spotify:track:1", "Alba di vetro", "Aurora Viola", LibraryKind.TRACK),
            LibraryItem("spotify:track:2", "Correnti", "Marea", LibraryKind.TRACK)))))
        show { WithQueue(controls) { ContextScreen(app, list, "Notturni", onPlaying = {}) } }
    }

    private fun keep(arrived: Boolean) {
        val credential = File(app.filesDir, "librespot/reusable/credentials.json")
        credential.parentFile!!.mkdirs()
        credential.writeText("""{"auth_type":1,"username":"synthetic-preview","auth_data":"AQ=="}""")
        val authority = app.downloads.authority
        assertTrue(authority.confirm("synthetic-preview", authority.startTicket()))
        val access = authority.capture()!!
        app.downloads.keep(access, list, "Notturni")
        val files = app.downloads.store.forAccount(access)
        files.setTracks(list, listOf(track, "spotify:track:0000000000000000000001"), whole = true)
        if (arrived) {
            files.partFile(track)!!.apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
            assertTrue(files.adopt(track, """{"uri":"$track","format":"OGG_VORBIS_160","name":"Canzone","artists":[]}"""))
        }
        app.downloads.changed(schedule = false)
    }

    private fun kept() = app.downloads.store.isKept(list)

    private fun turnOff() {
        scrollTo(R.string.keep_on_watch)
        compose.onNode(hasText(text(R.string.keep_on_watch)) and isToggleable()).performClick()
        compose.waitForIdle()
    }

    @Test fun g3_04_deletingWhatIsOnTheWatchAsksFirst() {
        openContext()
        compose.runOnIdle { keep(arrived = true) }
        turnOff()
        compose.onNodeWithText("Eliminare dall’orologio?").assertIsDisplayed()
        compose.onNodeWithText("1 brano già scaricato").assertIsDisplayed()
        Thread.sleep(200)
        assertTrue("nothing goes before the answer", kept())
        compose.onNodeWithContentDescription("Annulla").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Eliminare dall’orologio?").assertDoesNotExist()
        assertTrue(kept())
        turnOff()
        compose.onNodeWithContentDescription("Elimina").performClick()
        compose.waitUntil(5_000) { !kept() }
    }

    @Test fun g3_04_withNothingOnTheWatchTheSwitchJustGoesOff() {
        openContext()
        compose.runOnIdle { keep(arrived = false) }
        turnOff()
        compose.onNodeWithText("Eliminare dall’orologio?").assertDoesNotExist()
        compose.waitUntil(5_000) { !kept() }
    }

    @Test fun aKeptSongIsFoundByItselfWithoutTheNetwork() {
        compose.runOnIdle { keep(arrived = true) }
        assertEquals(listOf("Canzone"), app.downloads.store.offlineTracks(track).map { it.name })
        assertTrue(app.downloads.store.offlineTracks("spotify:track:0000000000000000000001").isEmpty())
    }

    // --- G3-40: Downloads ---------------------------------------------------------------

    @Test fun g3_40_aListNotReadYetIsBeingPrepared() {
        keep(arrived = false)
        app.downloads.store.forAccount(app.downloads.authority.capture()!!).keep("spotify:album:b", "Riflessi")
        app.downloads.changed(schedule = false)
        show { WatchDownloadsScreen(app.downloads, app.art, onOpen = { _, _ -> }) }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Riflessi"))
        compose.onNode(hasText("Riflessi") and hasText("In preparazione")).assertExists()
        compose.onNodeWithText(app.getString(R.string.kept_progress, 0, 0), substring = true).assertDoesNotExist()
    }

    // --- G3-19: the AirPods' battery ----------------------------------------------------

    @Test fun g3_19_theBatterySaysChargingAndTwoDashesForUnknown() {
        show { AirPodsBatteryContent(AirPodsBatteryModel(left = 20, right = null, case = 80, caseCharging = true), R.string.wf_i15_no_fresh_reading) }
        compose.onNode(hasText("Sinistra") and hasText("20%")).assertExists()
        val unknown = compose.onNode(hasText("Destra") and hasText("--")).fetchSemanticsNode()
        assertEquals(text(R.string.wf_i15_unknown), unknown.config.getOrNull(SemanticsProperties.StateDescription))
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Custodia"))
        compose.onNode(hasText("Custodia") and hasText("80% · in carica")).assertExists()
    }

    @Test fun g_4_anOldReadingStaysAndSaysItIsOld() {
        show { AirPodsBatteryContent(AirPodsBatteryModel(left = 20, right = 60, stale = setOf(AirPodsBatteryReceipt.Component.LEFT)), R.string.wf_i15_no_fresh_reading) }
        compose.onNode(hasText("Sinistra") and hasText("20% · non aggiornata")).assertExists()
        compose.onNode(hasText("Destra") and hasText("60%")).assertExists()
    }

    // --- F-38: one choice for automatic updates -----------------------------------------

    private fun hello(autoUpdate: Boolean?, setAt: Long = 1_000, node: String = "phone") = app.link.onHello(
        Hello(Role.PHONE, "4.0.0", 40, wantsReply = false, autoUpdate = autoUpdate, settingsSetAtEpochMs = setAt, sentAtEpochMs = setAt), node)

    /** The same choice as the Data Layer brings it, by itself. */
    private fun left(autoUpdate: Boolean, setAt: Long, node: String = "phone", sentAt: Long = setAt, channel: String = "stable") =
        app.link.onSettings(node, WearCodec.encode(PhoneSettings.serializer(), PhoneSettings(autoUpdate, channel, setAt, sentAt)))

    @Test fun f_38_theWatchFollowsThePhonesChoice() {
        val updater = app.updater
        assertTrue(updater.autoUpdate)
        hello(false)
        assertFalse(updater.autoUpdate)
        hello(true, setAt = 2_000)
        assertTrue(updater.autoUpdate)
        // A phone of before the field: the watch's own choice counts again.
        app.getSharedPreferences("watch_update", Context.MODE_PRIVATE).edit().putBoolean("auto", false).commit()
        hello(null)
        assertFalse(updater.autoUpdate)
    }

    @Test fun f_38_aChoiceMadeWhileTheWatchWasAwayArrivesWithoutAHello() {
        hello(true, setAt = 1_000)
        left(false, setAt = 2_000, channel = "beta")
        assertFalse(app.updater.autoUpdate)
        assertEquals("beta", dev.pampa.fluidify.wear.update.UpdateChannelPrefs.word(app))
    }

    @Test fun f_38_whicheverWayItCameTheLaterChoiceWins() {
        // Old news from the Data Layer, after a newer hello.
        hello(false, setAt = 5_000)
        left(true, setAt = 3_000, sentAt = 9_000)
        assertFalse(app.updater.autoUpdate)
        // A hello written before the last choice, and delivered after it.
        left(true, setAt = 7_000)
        hello(false, setAt = 6_000)
        assertTrue(app.updater.autoUpdate)
        // The same choice again changes nothing.
        left(true, setAt = 7_000)
        assertTrue(app.updater.autoUpdate)
    }

    @Test fun f_38_anotherPhoneIsFollowedFromTheMomentItSpeaks() {
        hello(false, setAt = 5_000, node = "old phone")
        // Its settings are older than the other's, and it is the one the watch has now.
        hello(true, setAt = 1_000, node = "new phone")
        assertTrue(app.updater.autoUpdate)
        left(false, setAt = 5_000, node = "old phone", sentAt = 900)
        assertTrue("what the old one had left behind", app.updater.autoUpdate)
    }

    @Test fun f_38_thePageShowsThePhonesChoiceAndKeepsItsSwitchForAnOldPhone() {
        hello(false)
        show { MoreScreen(FakeControls(sampleSnapshot()), onOutput = {}, updater = app.updater) }
        scrollTo(R.string.auto_update)
        compose.onNode(hasText(text(R.string.auto_update)) and hasText("No · Si sceglie sul telefono")).assertExists()
        compose.onNode(hasText(text(R.string.auto_update)) and isToggleable()).assertDoesNotExist()
        compose.runOnIdle { hello(null) }
        scrollTo(R.string.auto_update)
        compose.onNode(hasText(text(R.string.auto_update)) and isToggleable()).assertExists()
    }

    @Test fun f_38_withThePhoneGoneTheChoiceIsMadeHereAndGivenBackWhenItReturns() {
        hello(false)
        app.link.onPhoneMissing()
        assertFalse("nothing changes by itself", app.updater.autoUpdate)
        show { MoreScreen(FakeControls(sampleSnapshot()), onOutput = {}, updater = app.updater) }
        scrollTo(R.string.auto_update)
        val switch = compose.onNode(hasText(text(R.string.auto_update)) and isToggleable())
        switch.assertIsOff().performClick()
        compose.waitForIdle()
        switch.assertIsOn()
        assertTrue(app.updater.autoUpdate)
        compose.runOnIdle { hello(false) }
        assertFalse(app.updater.autoUpdate)
        compose.onNode(hasText(text(R.string.auto_update)) and isToggleable()).assertDoesNotExist()
    }

    @Test fun f_38_aPhoneNotHeardForAWeekIsGoneAndOneAwayForADayIsNot() {
        val now = System.currentTimeMillis()
        val day = 24 * 60 * 60_000L
        AutoUpdatePrefs.onHeard(app, now - 6 * day)
        assertFalse(AutoUpdatePrefs.phoneIsGone(app, LinkStatus.UNREACHABLE, now))
        app.getSharedPreferences(PhoneLink.PREFS, Context.MODE_PRIVATE).edit().putLong(AutoUpdatePrefs.KEY_HEARD, now - 8 * day).commit()
        assertTrue(AutoUpdatePrefs.phoneIsGone(app, LinkStatus.UNREACHABLE, now))
        assertFalse(AutoUpdatePrefs.phoneIsGone(app, LinkStatus.CONNECTED, now))
        // The watch's own updater goes by the same count: the music alone is the phone being there.
        assertFalse(AutoUpdatePrefs.phoneHeardLately(app, now))
        AutoUpdatePrefs.onHeard(app, now - 6 * day)
        assertTrue(AutoUpdatePrefs.phoneHeardLately(app, now))
        val prefs = app.getSharedPreferences(PhoneLink.PREFS, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        assertFalse("never heard", AutoUpdatePrefs.phoneHeardLately(app, now))
        prefs.edit().putLong(AutoUpdatePrefs.KEY_LAST_HELLO, now - 2 * day).commit()
        assertTrue("the hello of a version before", AutoUpdatePrefs.phoneHeardLately(app, now))
    }

    // --- The tile's colour --------------------------------------------------------------

    @Test fun theTileWearsTheCoversColourAndIndigoOnlyWhenEmpty() {
        val pink = Color(0xFFD53A9D)
        val brand = fluidifyTileColors()
        assertEquals(argb(liftForBlack(pink)), fluidifyTileColors(pink).primary.staticArgb)
        assertEquals(argb(liftForBlack(FluidifyWearBrand.dark)), brand.primary.staticArgb)
        // The next song's cover is still on its way: the last colour stays, no flash of indigo.
        storeSampleCover(app.art)
        val cover = CoverImages.accent(app.art, SampleArtKey)
        assertNotNull(cover)
        assertEquals(cover, CoverImages.accent(app.art, "not-here-yet"))
    }

    private fun argb(color: Color) = android.graphics.Color.argb(
        (color.alpha * 255 + .5f).toInt(), (color.red * 255 + .5f).toInt(), (color.green * 255 + .5f).toInt(), (color.blue * 255 + .5f).toInt())
}
