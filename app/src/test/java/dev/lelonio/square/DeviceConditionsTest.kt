// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.AvailableAppUpdate
import dev.antigravity.fluidengine.foundation.FluidConditions
import dev.antigravity.fluidengine.foundation.FluidDeviceConditions
import dev.antigravity.fluidengine.foundation.FluidThermal
import dev.antigravity.fluidengine.foundation.UpdateChannel
import dev.antigravity.fluidengine.net.EngineConditions
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateController
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.foundation.AppUpdateInstallState
import dev.antigravity.fluidengine.foundation.AppUpdater
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.AppLanguages
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadSettingsStore
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.accountDataTestContext
import dev.lelonio.square.download.DownloadQueue
import dev.lelonio.square.ui.SquareAppPlayerTest
import dev.lelonio.square.ui.theme.SquareTheme
import dev.lelonio.square.update.LocalUpdateController
import dev.lelonio.square.update.UpdatePrompt
import java.io.File
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What asks for patience, and the word for it. */
private val costly = mapOf(
    FluidConditions(metered = true) to R.string.component_metered,
    FluidConditions(metered = true, roaming = true) to R.string.component_roaming,
    FluidConditions(powerSave = true) to R.string.component_power_save,
    FluidConditions(thermal = FluidThermal.Serious) to R.string.component_hot,
)

/** E-309: the start of the app has the engine read the phone's conditions, once, and stop with it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = SquareApplication::class)
class DeviceConditionsStartTest {
    @Test fun theAppReadsTheConditionsOnce() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        assertTrue(EngineConditions.isInstalled)
        runBlocking { withTimeout(10_000) { FluidDeviceConditions.state.first { it.known } } }
        app.onTerminate()
        assertFalse(EngineConditions.isInstalled)
        assertFalse(FluidDeviceConditions.current.known)
    }
}

/** The proposal of an update, the app's own, with the phone in each of those conditions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = SquareApplication::class, shadows = [SquareAppPlayerTest.NoStartup::class], qualifiers = "w411dp-h1200dp")
class CostlyUpdateTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    @After fun reset() = FluidDeviceConditions.reset()

    private var installs = 0
    private val updater = object : AppUpdater {
        override suspend fun check(currentVersionName: String, channel: UpdateChannel, ignoredVersion: String) =
            Result.success<AvailableAppUpdate?>(AvailableAppUpdate("9.0.0", "", "", "a.apk", "https://example.invalid/a.apk", 20_000_000, "a".repeat(64)))
        override fun install(update: AvailableAppUpdate): Flow<AppUpdateInstallState> = flow { installs++; kotlinx.coroutines.awaitCancellation() }
    }

    /** «Skip this version» was written down, and the sheet stayed where it was with nothing else moving. */
    @Test fun skippingItClosesTheSheet() {
        compose.setContent {
            val scope = rememberCoroutineScope()
            val update = remember { FluidUpdateController(updater, scope, "3.0.1").also { it.check() } }
            CompositionLocalProvider(LocalUpdateController provides update) {
                SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                    val ground = rememberGlassBackdrop()
                    val modal = rememberFluidGlassModalHostState()
                    CompositionLocalProvider(LocalGlassBackdrop provides ground, LocalFluidGlassModalHostState provides modal,
                        LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                        Box(Modifier.fillMaxSize()) { UpdatePrompt(); FluidGlassModalHost(modal, ground) }
                    }
                }
            }
        }
        compose.waitForIdle()
        val skip = app.words.getString(R.string.component_update_skip)
        compose.onNodeWithText(skip).performClick()
        compose.waitForIdle()
        assertTrue("still in front of the music", compose.onAllNodesWithText(skip).fetchSemanticsNodes().isEmpty())
        assertEquals("9.0.0", app.preferences.skippedUpdate())
    }

    @Test fun itSaysWhyAndGoesAheadInEveryLanguage() {
        val tags = AppLanguages.map { it.first }.filter { it.isNotBlank() }
        assertEquals(8, tags.size)
        val shown = mutableStateOf(tags.first() to 0)
        compose.setContent {
            key(shown.value) {
                val words = remember { app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(shown.value.first)) }) }
                val scope = rememberCoroutineScope()
                val update = remember { FluidUpdateController(updater, scope, "3.0.1").also { it.check() } }
                CompositionLocalProvider(LocalContext provides words, LocalConfiguration provides words.resources.configuration,
                    LocalUpdateController provides update) {
                    SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                        val ground = rememberGlassBackdrop()
                        val modal = rememberFluidGlassModalHostState()
                        CompositionLocalProvider(LocalGlassBackdrop provides ground, LocalFluidGlassModalHostState provides modal,
                            LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                            Box(Modifier.fillMaxSize()) { UpdatePrompt(); FluidGlassModalHost(modal, ground) }
                        }
                    }
                }
            }
        }
        var turn = 0
        for (tag in tags) {
            val words = app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }).resources
            fun show(conditions: FluidConditions) {
                FluidDeviceConditions.publish(conditions)
                compose.runOnIdle { shown.value = tag to ++turn }
                compose.waitForIdle()
            }
            for ((conditions, reason) in costly) {
                show(conditions)
                val why = words.getString(R.string.component_update_wait, words.getString(reason))
                assertEquals("$tag: $why", 1, compose.onAllNodesWithText(why, substring = true).fetchSemanticsNodes().size)
                assertTrue("$tag: as it was", compose.onAllNodesWithText(words.getString(R.string.update_install)).fetchSemanticsNodes().isEmpty())
                val before = installs
                compose.onNodeWithText(words.getString(R.string.component_update_anyway)).performClick()
                compose.waitForIdle()
                assertEquals("$tag: it starts", before + 1, installs)
            }
            for (quiet in listOf(FluidConditions(), FluidConditions(powerSave = true, charging = true), FluidConditions.Unknown)) {
                show(quiet)
                compose.onNodeWithText(words.getString(R.string.update_install)).assertExists()
                assertTrue(compose.onAllNodesWithText(words.getString(R.string.component_update_anyway)).fetchSemanticsNodes().isEmpty())
            }
        }
    }
}

/** What must not change: the songs being downloaded, and the music. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ConditionsLeaveTheMusicAloneTest {
    @After fun reset() = FluidDeviceConditions.reset()

    @Test fun aDownloadGoesOnAndAWaitKeepsItsReason() = runTest {
        val all = costly.keys + FluidConditions(metered = true, dataSaver = true) + FluidConditions(online = false, connected = false)
        for (conditions in all) {
            FluidDeviceConditions.reset()
            val context: Context = accountDataTestContext()
            val fixture = AccountLocalDataFixture()
            val access = fixture.connect()
            val settings = DownloadSettingsStore(context, fixture.accounts)
            val store = DownloadStore(context, StandardTestDispatcher(testScheduler), { f, s -> f.parentFile?.mkdirs(); f.writeText(s) }, fixture.accounts)
            val songs = (1..3).map { CatalogTrack("spotify:track:$it", "Song $it", "Band") }
            songs.forEach { store.addSingle(access, it) }
            var link = DownloadQueue.Link.UNMETERED
            val asked = mutableListOf<String>()
            val queue = DownloadQueue(context, store, settings, backgroundScope, { uri, _ ->
                asked += uri
                // They change with a song half way: the phone gets hot, the battery saver comes on.
                FluidDeviceConditions.publish(conditions)
                """{"trackId":"${uri.takeLast(1)}","format":"OGG_320","bytes":42,"downloadedAt":123}"""
            }, {}, { true }, { link }, extrasOverride = { _, _ -> }, transferDispatcher = StandardTestDispatcher(testScheduler))
            try {
                queue.wake(); runCurrent(); advanceTimeBy(5_000); runCurrent()
                assertEquals("$conditions", songs.map { it.uri }, asked)
                assertEquals("$conditions", songs.map { it.uri }.toSet(), store.files.value.keys)
                // On a metered link with "Wi-Fi only" it waits for the Wi-Fi, and says so; allowed, it goes.
                link = DownloadQueue.Link.METERED
                store.addSingle(access, CatalogTrack("spotify:track:4", "Song 4", "Band"))
                queue.wake(); runCurrent()
                assertEquals("$conditions", 3, asked.size)
                assertEquals("$conditions", DownloadQueue.Waiting.WIFI, queue.status.value.waiting)
                settings.setWifiOnly(false)
                advanceTimeBy(1_500); runCurrent()
                assertEquals("$conditions", 4, asked.size)
                assertNull(queue.status.value.waiting)
            } finally { queue.stop() }
        }
    }

    /**
     * The player, the songs' downloads and their quality cannot stop for a condition nobody there reads. Every file that
     * does, in the app and in the engine's modules it carries: a new one, at the next engine, is to be looked at.
     */
    @Test fun nobodyInTheMusicReadsThem() {
        val root = File("..").canonicalFile
        val ours = listOf("app/src/main", "core/src/main", "soloist/src/main")
        val modules = File(root, "app/build.gradle.kts").readText().let { Regex("""project\(":(engine-[a-z-]+)"\)""").findAll(it).map { found -> found.groupValues[1] }.toMutableSet() }
        val looked = mutableSetOf<String>()
        while (modules.any { it !in looked }) for (module in modules.toList()) if (looked.add(module))
            Regex("""project\(':(engine-[a-z-]+)'\)""").findAll(File(root, "engine/$module/build.gradle").readLines().filterNot { it.trim().startsWith("//") }.joinToString("\n")).forEach { modules += it.groupValues[1] }
        assertTrue("$modules", "engine-ui" in modules && "engine-net" in modules)
        assertFalse("its transfers do stop for them", "engine-transfer" in modules)
        val read = Regex("""FluidDeviceConditions|EngineConditions\b""")
        val readers = (ours + modules.map { "engine/$it/src/main" }).flatMap { File(root, it).walkTopDown().filter { file -> file.extension == "kt" } }
            .filter { file -> read.containsMatchIn(file.readLines().filterNot { line -> line.trim().let { it.startsWith("*") || it.startsWith("//") || it.startsWith("/*") } }.joinToString("\n")) }
            .map { it.name }.toSet()
        assertEquals(setOf("SquareApplication.kt", "EngineConditions.kt", "FluidConditions.kt", "FluidUpdateUi.kt", "GlassLightEnvironment.kt",
            "AndroidFluidHaptics.kt", "FluidEmptyStatePresets.kt"), readers)
        val offline = ours.flatMap { File(root, it).walkTopDown().filter { file -> file.extension == "kt" } }
            .filter { Regex("FluidEmptyPreset").containsMatchIn(it.readText()) }
        assertEquals("the ready-made empty page that tries again by itself", emptyList<File>(), offline)
    }
}
