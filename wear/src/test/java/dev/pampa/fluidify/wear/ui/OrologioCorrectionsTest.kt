package dev.pampa.fluidify.wear.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.link.ArtStore
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.playback.VolumeControl
import dev.pampa.fluidify.wear.protocol.AccountState
import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.DeviceInfo
import dev.pampa.fluidify.wear.protocol.DeviceKind
import dev.pampa.fluidify.wear.protocol.DeviceList
import dev.pampa.fluidify.wear.protocol.LibraryItem
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.pampa.fluidify.wear.protocol.SleepInfo
import dev.pampa.fluidify.wear.screenshots.FakeControls
import dev.pampa.fluidify.wear.screenshots.Now
import dev.pampa.fluidify.wear.screenshots.Watch40
import dev.pampa.fluidify.wear.screenshots.Watch44
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.screenshots.WatchSmall
import dev.pampa.fluidify.wear.screenshots.installSynchronousImageLoader
import dev.pampa.fluidify.wear.screenshots.sampleSnapshot
import dev.pampa.fluidify.wear.screenshots.storeSampleCover
import dev.pampa.fluidify.wear.system.TileSizes
import dev.pampa.fluidify.wear.ui.browse.ContextScreen
import dev.pampa.fluidify.wear.ui.browse.LibraryScreen
import dev.pampa.fluidify.wear.ui.more.MoreScreen
import dev.pampa.fluidify.wear.ui.player.PlayerScreen
import dev.pampa.fluidify.wear.ui.player.UnlikeDialog
import dev.pampa.fluidify.wear.ui.sheets.EssentialsScreen
import dev.pampa.fluidify.wear.ui.sheets.OutputScreen
import dev.pampa.fluidify.wear.ui.sheets.VolumeScreen
import dev.pampa.fluidify.wear.update.WatchUpdater
import dev.pampa.fluidify.wear.update.shownVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * The defects of the watch found by the review of 21/12/2026 (docs/piano-4.0/revisioni/APP-21-12/G3.md
 * and F.md), one test each, by the review's own numbers.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "it-$Watch44")
class OrologioCorrectionsTest {
    @get:Rule val compose = createComposeRule()

    private val app: WearApp get() = ApplicationProvider.getApplicationContext()
    private lateinit var art: ArtStore
    private val connecting = "Connessione in corso"

    @Before fun setUp() {
        installSynchronousImageLoader(app)
        art = ArtStore(app)
        storeSampleCover(art)
    }

    private fun text(id: Int) = app.getString(id)

    /** The player's animations never end: its clock is moved by hand. */
    private fun still(fontScale: Float = 1f, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        show(fontScale, content)
        compose.mainClock.advanceTimeBy(1_200)
    }

    private fun show(fontScale: Float = 1f, content: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { WatchFrame { content() } }
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)
    }

    // --- G3-01: the player says what is wrong -------------------------------------------

    /**
     * How many times [text] is really on screen. In the unmerged tree and by hand, because the
     * capsule is one node for TalkBack, and that node carries the words of a line that was measured
     * and then left out: asking it, a notice nobody can see is "displayed".
     */
    private fun placed(text: String): Int = compose.onAllNodesWithText(text, useUnmergedTree = true)
        .fetchSemanticsNodes().count { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0 }

    private fun noticeOverASong(fontScale: Float) {
        still(fontScale) { PlayerScreen(FakeControls(sampleSnapshot()), art, onQueue = {}, onOutput = {}, onEssentials = {}, status = connecting) }
        assertEquals(1, placed(connecting))
    }

    @Test @Config(qualifiers = "it-$WatchSmall") fun g3_01_noticeOnTheSmallestWatch() = noticeOverASong(1f)
    @Test @Config(qualifiers = "it-$WatchSmall") fun g3_01_noticeOnTheSmallestWatchLargeText() = noticeOverASong(1.3f)
    @Test @Config(qualifiers = "it-$Watch40") fun g3_01_noticeOn40mm() = noticeOverASong(1f)
    @Test @Config(qualifiers = "it-$Watch40") fun g3_01_noticeOn40mmLargeText() = noticeOverASong(1.3f)
    @Test fun g3_01_noticeOn44mm() = noticeOverASong(1f)
    @Test fun g3_01_noticeOn44mmLargeText() = noticeOverASong(1.3f)

    private fun noticeWithNoSong(fontScale: Float) {
        still(fontScale) { PlayerScreen(FakeControls(null, LinkStatus.UNREACHABLE), art, onQueue = {}, onOutput = {}, onEssentials = {}) }
        assertEquals(1, placed(text(R.string.phone_unreachable)))
        // In its place, not over it (the copy that stays is the always-on one).
        assertEquals(1, placed(text(R.string.nothing_playing)))
    }

    @Test @Config(qualifiers = "it-$WatchSmall") fun g3_01_phoneAwayWithNoSongSmallest() = noticeWithNoSong(1f)
    @Test @Config(qualifiers = "it-$Watch40") fun g3_01_phoneAwayWithNoSong40mm() = noticeWithNoSong(1f)
    @Test fun g3_01_phoneAwayWithNoSong44mmLargeText() = noticeWithNoSong(1.3f)

    @Test @Config(qualifiers = "it-$WatchSmall") fun g3_01_theSongsTitleHasItsTurnToo() {
        still { PlayerScreen(FakeControls(sampleSnapshot()), art, onQueue = {}, onOutput = {}, onEssentials = {}, status = connecting) }
        // The title is always there once, in the plain copy that always-on shows.
        assertEquals(1 to 1, placed(connecting) to placed("Notturno sul lago"))
        compose.mainClock.advanceTimeBy(5_500)
        assertEquals(0 to 2, placed(connecting) to placed("Notturno sul lago"))
        compose.mainClock.advanceTimeBy(4_000)
        assertEquals(1 to 1, placed(connecting) to placed("Notturno sul lago"))
    }

    @Test fun g3_01_theOptionsRepeatTheNoticeWhole() {
        show { essentials(FakeControls(sampleSnapshot(), LinkStatus.SIGNATURE_MISMATCH)) }
        compose.onNodeWithText(text(R.string.signature_mismatch)).assertIsDisplayed()
        assertEquals(emptySet<String>(), cutTexts())
    }

    @Composable private fun essentials(controls: FakeControls, onBattery: (() -> Unit)? = {}) = EssentialsScreen(
        controls, onQueue = {}, onSleep = {}, onOpenContext = { _, _ -> }, onRadio = {}, onAirPodsBattery = onBattery,
    )

    // --- G3-02: explanations are not cut ------------------------------------------------

    /** The texts of the list on screen that end in an ellipsis or lose lines, from top to bottom. */
    private fun cutTexts(): Set<String> {
        val cut = linkedSetOf<String>()
        fun look() {
            compose.waitForIdle()
            val withLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
            for (node in compose.onAllNodes(withLayout, useUnmergedTree = true).fetchSemanticsNodes()) {
                val results = mutableListOf<TextLayoutResult>()
                compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) }
                results.filter { it.hasVisualOverflow }.forEach { cut += it.layoutInput.text.text }
            }
        }
        look()
        for (index in 0 until 60) {
            val there = runCatching { compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index) }.isSuccess
            if (!there) break
            look()
        }
        return cut
    }

    private fun nothingCutInMore(fontScale: Float) {
        val context = app as Context
        context.getSharedPreferences("watch_update", Context.MODE_PRIVATE).edit().clear()
            .putString("ready_version", "9.0.0").putString("ready_sha", "a".repeat(64)).putInt("session", 7).commit()
        File(context.filesDir, "watch-update").mkdirs()
        File(context.filesDir, "watch-update/ready.apk").writeText("cached bytes")
        val updater = WatchUpdater(app)
        runBlocking {
            updater.onInstallResult(Intent().putExtra("session", 7).putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_ABORTED))
        }
        val version = kotlinx.coroutines.flow.MutableStateFlow<String?>("4.0.0-beta.12\u00A0·\u00A0123")
        show(fontScale) {
            MoreScreen(FakeControls(sampleSnapshot()), onOutput = {}, updater = updater, phoneVersion = version,
                surfaces = app.surfacePrefs, standalone = app.standalone, onDownloads = {})
        }
        assertEquals(emptySet<String>(), cutTexts())
    }

    @Test fun g3_02_nothingCutInMore() = nothingCutInMore(1f)
    @Test @Config(qualifiers = "it-$WatchSmall") fun g3_02_nothingCutInMoreSmallest() = nothingCutInMore(1.3f)
    @Test @Config(qualifiers = "de-$WatchSmall") fun g3_02_nothingCutInMoreGerman() = nothingCutInMore(1.3f)

    @Test @Config(qualifiers = "fr-$WatchSmall") fun g3_02_nothingCutInMoreFrench() = nothingCutInMore(1.3f)

    /** Two builds of one release are told apart by their code (25/12): the watch's own, and the phone's from its hello. */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test @Config(qualifiers = "it-$WatchSmall") fun theVersionsAreReadWithTheirCodes() {
        val hello = dev.pampa.fluidify.wear.protocol.Hello(dev.pampa.fluidify.wear.protocol.Role.PHONE, "3.0.0", 41)
        assertEquals("3.0.0\u00A0·\u00A041", hello.shownVersion)
        assertEquals("a hello with no code", "3.0.0", hello.copy(versionCode = 0).shownVersion)
        val phone = kotlinx.coroutines.flow.MutableStateFlow<String?>(hello.shownVersion)
        show(1.3f) { MoreScreen(FakeControls(sampleSnapshot()), onOutput = {}, phoneVersion = phone) }
        val own = "${dev.pampa.fluidify.wear.BuildConfig.VERSION_NAME}\u00A0·\u00A0${dev.pampa.fluidify.wear.BuildConfig.VERSION_CODE}"
        val row = "Orologio $own · telefono 3.0.0\u00A0·\u00A041"
        scrollTo(hasText(row))
        compose.onNodeWithText(row).assertIsDisplayed()
        System.getenv("FOTO_VERSIONE")?.let {
            compose.onNode(androidx.compose.ui.test.isRoot()).captureRoboImage(File(it), RoborazziOptions(taskType = RoborazziTaskType.Record))
        }
    }

    @Test @Config(qualifiers = "de-$WatchSmall") fun g3_02_nothingCutInTheSongsOptions() {
        val snapshot = sampleSnapshot().let { it.copy(track = it.track!!.copy(title = "Lago", artistUri = "spotify:artist:x")) }
        show(1.3f) { essentials(FakeControls(snapshot)) }
        assertEquals(emptySet<String>(), cutTexts())
    }

    @Test @Config(qualifiers = "it-$WatchSmall") fun g3_02_nothingCutInTheLibrary() {
        show(1.3f) { LibraryScreen(onSection = { _, _ -> }, onWatchDownloads = {}) }
        assertEquals(emptySet<String>(), cutTexts())
    }

    // --- G3-14, G3-37: the volume -------------------------------------------------------

    private fun volume(snapshot: dev.pampa.fluidify.wear.protocol.PlaybackSnapshot, link: LinkStatus = LinkStatus.CONNECTED) {
        val controls = FakeControls(snapshot, link)
        val volume = VolumeControl(CoroutineScope(Dispatchers.Unconfined), controls).apply { sync(0.62f) }
        still { VolumeScreen(controls, volume) }
    }

    @Test fun g3_14_aFixedVolumeSaysSoAndItsButtonsAreOff() {
        volume(sampleSnapshot(device = DeviceInfo("spk", "Cassa cucina", DeviceKind.SPEAKER, volume = 0f, canSetVolume = false)))
        compose.onNodeWithContentDescription(text(R.string.volume_down)).assertIsNotEnabled()
        compose.onNodeWithContentDescription(text(R.string.volume_up)).assertIsNotEnabled()
        compose.onNodeWithText("Questo dispositivo non fa regolare il volume").assertIsDisplayed()
        compose.onNodeWithText("0", substring = false).assertDoesNotExist()
    }

    @Test fun g3_14_withThePhoneAwayTheButtonsAreOffAndThePageSaysWhy() {
        volume(sampleSnapshot(), LinkStatus.UNREACHABLE)
        compose.onNodeWithContentDescription(text(R.string.volume_up)).assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.phone_unreachable)).assertIsDisplayed()
    }

    @Test fun g3_37_theNumberIsAPercentageAndTheDeviceDoesNotTouchTheButtons() {
        volume(sampleSnapshot())
        compose.onNodeWithText("62%").assertIsDisplayed()
        val name = compose.onNodeWithText("Galaxy S25").fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithContentDescription(text(R.string.volume_down)).fetchSemanticsNode().boundsInRoot
        assertTrue("6 dp between ${name.bottom} and ${button.top}", button.top - name.bottom >= 6 * 2 - 1)
    }

    // --- G3-15, "Add to queue": the song's options --------------------------------------

    @Test fun g3_15_noBatteryRowForWhoHasNoAirPods() {
        show { essentials(FakeControls(sampleSnapshot())) }
        compose.onNodeWithText(text(R.string.orologio_name_queue)).assertIsDisplayed()
        compose.onNodeWithText("Cuffie").assertDoesNotExist()
    }

    // --- G3-16, repeat, G3-41, F-27: "More" ---------------------------------------------

    @Test fun g3_16_shuffleIsASwitch() {
        show { MoreScreen(FakeControls(sampleSnapshot()), onOutput = {}) }
        scrollTo(hasText(text(R.string.shuffle)))
        compose.onNode(hasText(text(R.string.shuffle)) and isToggleable()).assertIsOn()
    }

    @Test fun repeatNamesWhatItRepeats() {
        show { MoreScreen(FakeControls(sampleSnapshot()), onOutput = {}) }
        scrollTo(hasText(text(R.string.repeat)))
        compose.onNode(hasText(text(R.string.repeat)) and hasText("Tutti i brani")).assertExists()
    }

    @Test fun g3_41_theTimerSaysWhenItStops() {
        val end = Now + 25 * 60_000L
        show { MoreScreen(FakeControls(sampleSnapshot().copy(sleep = SleepInfo(endsAtEpochMs = end))), onOutput = {}) }
        val hour = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(end))
        scrollTo(hasText(text(R.string.sleep_timer)))
        compose.onNode(hasText(text(R.string.sleep_timer)) and hasText(app.getString(R.string.sleep_ends_at, hour))).assertExists()
    }

    @Test fun f_27_theHeadphonesProposalIsNotOnWithoutNotifications() {
        shadowOf(app as Application).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(app as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        show { MoreScreen(FakeControls(sampleSnapshot()), onOutput = {}, standalone = app.standalone) }
        scrollTo(hasText(text(R.string.headphone_prompt)))
        compose.onNode(hasText(text(R.string.headphone_prompt))).assertIsOff()
        compose.onNode(hasText(text(R.string.headphone_prompt)) and hasText(text(R.string.notifications_blocked))).assertExists()
    }

    // --- G3-17: the engine's dialogs ----------------------------------------------------

    @Test fun g3_17_theUnlikeQuestionIsTheEngines() {
        show { UnlikeDialog(visible = true, title = "Notturno sul lago", onConfirm = {}, onDismiss = {}) }
        compose.onNode(hasTestTag("fluid-wear-dialog")).assertExists()
        compose.onNodeWithText("Notturno sul lago").assertExists()
    }

    // --- G3-38, G3-42: the player -------------------------------------------------------

    @Test fun g3_38_theTitleStepsBackWhileTheVolumeTurns() {
        val controls = FakeControls(sampleSnapshot(artKey = null))
        val volume = VolumeControl(CoroutineScope(Dispatchers.Unconfined), controls).apply { sync(0.5f) }
        still { PlayerScreen(controls, art, onQueue = {}, onOutput = {}, onEssentials = {}, volume = volume) }
        val before = brightestOfTheTitle()
        compose.runOnUiThread { volume.turn(2) }
        compose.mainClock.advanceTimeBy(700)
        assertTrue(volume.visible.value)
        val during = brightestOfTheTitle()
        assertTrue("title at $before, then at $during", during < before / 2)
    }

    /** Over the first line only, above the volume's disc. */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun brightestOfTheTitle(): Int {
        val root = compose.onNodeWithText("Notturno sul lago", useUnmergedTree = false).fetchSemanticsNode().boundsInRoot
        val shot = File(app.cacheDir, "title.png")
        compose.onNode(androidx.compose.ui.test.isRoot()).captureRoboImage(shot, RoborazziOptions(taskType = RoborazziTaskType.Record))
        val bitmap = android.graphics.BitmapFactory.decodeFile(shot.path)
        val discTop = (bitmap.height * (0.5f - 0.29f)).toInt()
        var brightest = 0
        for (y in root.top.toInt() until minOf(root.bottom.toInt(), discTop)) for (x in root.left.toInt() until root.right.toInt()) {
            brightest = maxOf(brightest, android.graphics.Color.green(bitmap.getPixel(x, y)))
        }
        return brightest
    }

    @Test fun g3_42_talkBackHearsWhatHoldingTheHeartDoes() {
        still { PlayerScreen(FakeControls(sampleSnapshot()), art, onQueue = {}, onOutput = {}, onEssentials = {},
            onAddToPlaylist = {}, onAirPodsBattery = {}) }
        // On the node TalkBack lands on, the one with the name, not on a box around it.
        fun heldName(disc: Int) = compose.onNodeWithContentDescription(text(disc)).fetchSemanticsNode()
            .config.getOrNull(SemanticsActions.OnLongClick)?.label
        assertEquals(text(R.string.add_to_playlist), heldName(R.string.like))
        assertEquals(text(R.string.wf_i15_battery_action), heldName(R.string.audio_output))
    }

    // --- G3-41, M-1: the outputs --------------------------------------------------------

    @Test fun g3_41_noOtherDeviceIsSaid() {
        show { OutputScreen(FakeControls(sampleSnapshot()), load = { Result.success(DeviceList(emptyList(), activeId = null)) }, onChosen = {}) }
        scrollTo(hasText("Nessun altro dispositivo"))
    }

    @Test fun m_1_theOutputsAreAskedAgainByPullingDown() {
        var asked = 0
        show {
            OutputScreen(FakeControls(sampleSnapshot()), load = { asked++; Result.success(DeviceList(listOf(DeviceInfo("tv", "TV", DeviceKind.TV)), activeId = null)) }, onChosen = {})
        }
        compose.waitForIdle()
        assertEquals(1, asked)
        pull()
        assertEquals(2, asked)
    }

    /** The pull as TalkBack offers it. */
    private fun pull() {
        val list = compose.onNode(SemanticsMatcher("can be refreshed") { node ->
            node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == "Aggiorna" }
        }).fetchSemanticsNode()
        compose.runOnIdle { list.config[SemanticsActions.CustomActions].first { it.label == "Aggiorna" }.action() }
        compose.waitForIdle()
    }

    // --- G3-41, M-3, M-4: a playlist ----------------------------------------------------

    private fun signedIn() = app.link.accountSessions.accept(AccountState(
        true, "synthetic-preview", localDataSession = "synthetic-preview-session", localDataNamespace = "synthetic-preview"))

    private fun page(vararg tracks: LibraryItem, reason: String? = null) = ContextPage(
        uri = "spotify:playlist:a", title = "Notturni", tracks = tracks.toList(), unavailableReason = reason)

    private val lago = LibraryItem("spotify:track:0000000000000000000001", "Notturno sul lago", "Aurora Viola", LibraryKind.TRACK)
    private val correnti = LibraryItem("spotify:track:0000000000000000000002", "Correnti", "Marea", LibraryKind.TRACK)

    private fun openContext(page: ContextPage) {
        signedIn()
        app.library.seed(contexts = listOf(page))
        show { ContextScreen(app, page.uri, page.title, onPlaying = {}) }
        // The phone is not there: the fetch gives up, and what was kept stays.
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text(R.string.loading)).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun g3_41_anEmptyListCannotBePlayed() {
        openContext(page())
        compose.onNodeWithContentDescription(text(R.string.play)).assertIsNotEnabled()
        compose.onNodeWithContentDescription(text(R.string.shuffle)).assertIsNotEnabled()
    }

    @Test fun m_3_anUnavailableListCanBeAskedForAgain() {
        openContext(page(reason = "Accedi sul telefono"))
        compose.onNodeWithText("Accedi sul telefono").assertExists()
        compose.onNodeWithText(text(R.string.retry)).assertExists()
    }

    @Test fun m_4_theSongPlayingIsMarkedInItsList() {
        app.state.accept(sampleSnapshot())
        openContext(page(correnti, lago))
        scrollTo(hasText("Notturno sul lago"))
        val row = compose.onNodeWithText("Notturno sul lago").fetchSemanticsNode()
        assertEquals(true, row.config.getOrNull(SemanticsProperties.Selected))
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertCountEquals(1)
    }

    // --- G3-18: the tile ----------------------------------------------------------------

    @Test fun g3_18_theTilesButtonsAreNeverUnder48dp() {
        for (width in listOf(192f, 204f, 216f, 228f, 240f)) {
            val sizes = TileSizes.of(width)
            assertTrue("$width dp: ${sizes.side}", sizes.side >= 48f)
            assertTrue("$width dp: cover ${sizes.centre}", sizes.centre >= 52f)
        }
    }
}
