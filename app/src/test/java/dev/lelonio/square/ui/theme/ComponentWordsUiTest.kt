// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.theme

import android.app.Application
import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidUpdate
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateRelease
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateStage
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateUiState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidConnectionLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidFirstUseLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.action.LocalFluidActionLabels
import dev.antigravity.fluidengine.ui.fluid.activity.LocalFluidActivityLabels
import dev.lelonio.square.R
import dev.lelonio.square.data.AppLanguages
import dev.lelonio.square.ui.components.appAccountLabels
import dev.lelonio.square.ui.settings.localDiagnosticsLabels
import dev.lelonio.square.ui.settings.problemReportLabels
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "de-rDE")
class ComponentWordsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun germanWordsReachComponentsIncludingTalkBack() {
        var words = emptyList<String>()
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val labels = LocalFluidLabels.current
                val actual = listOf(
                    labels.viewer.share.showQr,
                    labels.viewer.share.saveToFiles,
                    labels.contentStates.retry,
                    LocalFluidFirstUseLabels.current.stepPosition(2, 3),
                    LocalFluidActionLabels.current.copy.succeeded,
                    LocalFluidActivityLabels.current.showDetails,
                    localDiagnosticsLabels().dataTitle,
                    rememberFluidifyUpdateStrings().skip,
                )
                SideEffect { words = actual }
            }
        }
        compose.runOnIdle {
            assertEquals(
                listOf(
                    "Als QR-Code anzeigen", "In Dateien speichern", "Erneut versuchen",
                    "Schritt 2 von 3", "Kopiert", "Details anzeigen", "Diagnosedaten", "Diese Version überspringen",
                ),
                words,
            )
        }
    }

    @Test fun changingOnlyTheAppLanguageUpdatesTheSameCompositionInAllEightLanguages() {
        val tags = AppLanguages.map { it.first }.filter { it.isNotBlank() }
        val language = mutableStateOf("de")
        var words = emptyMap<String, String>()
        val phone = ApplicationProvider.getApplicationContext<Application>()
        compose.setContent {
            val tag = language.value
            val app = remember(phone, tag) {
                phone.createConfigurationContext(Configuration(phone.resources.configuration).apply {
                    setLocale(Locale.forLanguageTag(tag))
                })
            }
            CompositionLocalProvider(LocalContext provides app, LocalConfiguration provides app.resources.configuration) {
                SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                    val common = LocalFluidLabels.current
                    val updates = rememberFluidifyUpdateStrings()
                    val data = localDiagnosticsLabels()
                    val report = problemReportLabels()
                    val release = FluidUpdateRelease("4.0")
                    val working = FluidUpdateUiState.Working(release, FluidUpdateStage.Verifying, "Verifica APK...")
                    val error = FluidUpdateUiState.Failed(release, "Spazio insufficiente per completare l'installazione.")
                    val actual = mapOf(
                        "Jam" to common.viewer.share.showQr,
                        "Wrapped" to common.viewer.share.saveToFiles,
                        "Content" to common.contentStates.retry,
                        "Guide" to LocalFluidFirstUseLabels.current.stepPosition(2, 3),
                        "Copy" to LocalFluidActionLabels.current.copy.succeeded,
                        "Activity" to LocalFluidActivityLabels.current.others(2),
                        "Network" to LocalFluidConnectionLabels.current.conditions.metered,
                        "Account" to appAccountLabels().signedOut,
                        "Data" to data.dataCount(2),
                        "Exit" to data.kindExit("low_memory"),
                        "Preview" to report.issueCredit("Alex", "Fluidify"),
                        "ZIP" to report.readmeLog("events.txt", 2),
                        "Update" to updates.lastCheckedHours(2),
                        "Stage" to checkNotNull(FluidUpdate.progressText(working.withAppWords(app.resources), updates)),
                        "Progress" to updates.downloading(50, "1 MB", "2 MB"),
                        "Error" to checkNotNull(FluidUpdate.progressText(error.withAppWords(app.resources), updates)),
                    )
                    SideEffect { words = actual }
                }
            }
        }
        assertEquals(8, tags.size)
        for (tag in tags) {
            compose.runOnIdle { language.value = tag }
            val resources = phone.createConfigurationContext(Configuration(phone.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(tag))
            }).resources
            val common = FluidLabels.fromResources(resources)
            val expected = with(resources) {
                mapOf(
                    "Jam" to common.viewer.share.showQr,
                    "Wrapped" to common.viewer.share.saveToFiles,
                    "Content" to common.contentStates.retry,
                    "Guide" to getString(R.string.component_step, 2, 3),
                    "Copy" to common.viewer.share.copied,
                    "Activity" to getQuantityString(R.plurals.component_activity_others, 2, 2),
                    "Network" to getString(R.string.component_metered),
                    "Account" to getString(R.string.component_account_sign_in),
                    "Data" to getQuantityString(R.plurals.component_diag_count, 2, 2),
                    "Exit" to getString(R.string.component_diag_memory),
                    "Preview" to getString(R.string.component_report_by, "Alex", "Fluidify"),
                    "ZIP" to getQuantityString(R.plurals.component_report_events, 2, "events.txt", 2),
                    "Update" to getQuantityString(R.plurals.component_update_hours, 2, 2),
                    "Stage" to getString(R.string.component_update_verifying),
                    "Error" to getString(R.string.component_update_storage),
                    "Progress" to getString(R.string.component_update_bytes, "1 MB", "2 MB", 50),
                )
            }
            compose.runOnIdle { assertEquals(tag, expected, words) }
        }
    }
}
