package dev.lelonio.square.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.antigravity.fluidengine.diagnostics.FluidDiagnostics
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsDataPage
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsLabels
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsSettingsGroup
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackHost
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabelResources
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabels
import dev.antigravity.fluidengine.feedback.fluidFeedbackLabels
import dev.antigravity.fluidengine.feedback.rememberFluidFeedbackState
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.lelonio.square.R
import dev.lelonio.square.ui.components.rememberAppWords
import dev.lelonio.square.ui.theme.TintedEngineGroup
import dev.lelonio.square.ui.theme.artworkGroupColors
import dev.lelonio.square.ui.theme.artworkPageReference

@Composable
internal fun FluidifyProblemReportHost(lab: FluidLab? = null, content: @Composable () -> Unit) {
    val appName = stringResource(R.string.app_name)
    val config = remember(appName) { FluidFeedbackConfig(appName) }
    FluidFeedbackHost(
        rememberFluidFeedbackState(config, lab = lab),
        labels = problemReportLabels(),
        shareLabels = LocalFluidLabels.current.viewer.share,
        content = content,
    )
}

/** The row, sheet, report preview and text in the ZIP share the app's Android resources. */
internal val ProblemReportWords = FluidFeedbackLabelResources(
    title = R.string.feedback_title,
    rowSubtitle = R.string.feedback_local_subtitle,
    whatsWrong = R.string.feedback_whats_wrong,
    whatsWrongPlaceholder = R.string.feedback_whats_wrong_placeholder,
    screenshot = R.string.feedback_screenshot,
    capturePage = R.string.feedback_capture_page,
    pickPhoto = R.string.feedback_pick_photo,
    markAgain = R.string.feedback_mark_again,
    removeScreenshot = R.string.feedback_remove_screenshot,
    screenshotDescription = R.string.feedback_screenshot_description,
    screenshotWarning = R.string.feedback_screenshot_warning,
    captureHint = R.string.feedback_capture_hint,
    captureAction = R.string.feedback_capture_action,
    captureCancel = R.string.feedback_capture_cancel,
    markTitle = R.string.feedback_mark_title,
    sends = R.string.feedback_sends,
    sendsScreenshot = R.string.feedback_sends_screenshot,
    sendsDevice = R.string.feedback_sends_device,
    sendsExperiments = R.plurals.feedback_sends_experiments,
    sendsCrashes = R.plurals.feedback_sends_crashes,
    sendsLog = R.plurals.feedback_sends_log,
    appSectionDetail = R.string.feedback_app_section_detail,
    showWhatSends = R.string.feedback_show_what_sends,
    hideWhatSends = R.string.feedback_hide_what_sends,
    credit = R.string.feedback_credit,
    creditPlaceholder = R.string.feedback_credit_placeholder,
    sendFile = R.string.feedback_prepare_zip,
    sendFileDetail = R.string.feedback_save_or_share,
    failed = R.string.feedback_failed,
    close = R.string.close,
    preparing = R.string.component_report_preparing,
    noDescription = R.string.component_report_no_text,
    untitled = R.string.component_report,
    where = R.string.component_report_where,
    experiments = R.string.component_report_features,
    crashes = R.string.component_report_crashes,
    log = R.string.component_report_log,
    logSummary = R.plurals.component_report_log_count,
    issueScreenshotHint = R.string.component_report_image,
    issueCredit = R.string.component_report_by,
    issueCreditAnonymous = R.string.component_report_from,
    rowApp = R.string.application,
    rowDevice = R.string.component_report_phone,
    rowLanguage = R.string.language,
    rowScreen = R.string.component_report_screen,
    rowAppearance = R.string.component_report_appearance,
    appearanceLight = R.string.component_report_light,
    appearanceDark = R.string.component_report_dark,
    appSectionPending = R.string.component_report_pending,
    appSectionEmpty = R.string.component_report_empty,
    appSectionTimedOut = R.string.component_report_timeout,
    appSectionFailed = R.string.component_report_error,
    appSectionCut = R.string.component_report_cut,
    appSectionEndOnly = R.string.component_report_end,
    appSectionNotInIssue = R.string.component_report_omitted,
    fileTitle = R.string.component_report,
    fileCredit = R.string.component_report_credit,
    readmeContents = R.string.component_report_files,
    readmeJson = R.string.component_report_json,
    readmeScreenshot = R.string.component_report_screenshot,
    readmeLog = R.plurals.component_report_events,
    readmePrivacy = R.string.component_report_privacy,
)

@Composable
internal fun problemReportLabels(): FluidFeedbackLabels = fluidFeedbackLabels(ProblemReportWords)

@Composable
internal fun SettingsDiagnosticsGroup(diagnostics: FluidDiagnostics, onOpenData: () -> Unit) {
    TintedEngineGroup {
        FluidDiagnosticsSettingsGroup(diagnostics, onOpenData, labels = localDiagnosticsLabels())
    }
}

@Composable
internal fun SettingsDiagnosticsPage(diagnostics: FluidDiagnostics, onBack: () -> Unit) {
    // This route is a sibling of SettingsScreen, so its headings need the same page protection.
    MaterialTheme(colorScheme = artworkGroupColors(page = artworkPageReference())) {
        TintedEngineGroup {
            FluidDiagnosticsDataPage(
                diagnostics, onBack, modifier = Modifier.settingsPageWash(), labels = localDiagnosticsLabels(),
            )
        }
    }
}

@Composable
internal fun localDiagnosticsLabels(): FluidDiagnosticsLabels = rememberAppWords {
    // Collection is local. The engine reuses consentSends and consentNever in the data page.
    FluidDiagnosticsLabels(
        settingTitle = getString(R.string.diagnostics_local_title),
        settingSubtitle = getString(R.string.diagnostics_local_subtitle),
        settingFootnote = getString(R.string.diagnostics_local_on),
        notSharedFootnote = getString(R.string.diagnostics_local_off),
        emptyTitle = getString(R.string.diagnostics_local_empty),
        emptyDetail = getString(R.string.diagnostics_local_empty_detail),
        dataTitle = getString(R.string.component_diag_title),
        dataCount = { getQuantityString(R.plurals.component_diag_count, it, it) },
        dataNone = getString(R.string.diagnostics_local_empty),
        // Straight above «consentSends» in the data page: two titles, one on the other (G3b-17). The one of the pair stays.
        whatHeader = "",
        onPhoneHeader = getString(R.string.component_diag_device),
        consentSends = getString(R.string.component_diag_included),
        sendsCrashes = getString(R.string.component_diag_crashes),
        sendsFrames = getString(R.string.component_diag_slow),
        sendsDevice = getString(R.string.component_diag_versions),
        consentNever = getString(R.string.component_diag_excluded),
        neverDetail = getString(R.string.component_diag_private),
        clear = getString(R.string.component_diag_clear),
        clearConfirmTitle = getString(R.string.component_diag_confirm),
        clearConfirm = getString(R.string.delete),
        cancel = getString(R.string.cancel),
        close = getString(R.string.close),
        kindCrash = getString(R.string.component_diag_crash),
        kindExit = { reason ->
            getString(when (reason) {
                "anr" -> R.string.component_diag_anr
                "low_memory" -> R.string.component_diag_memory
                "crash_native" -> R.string.component_diag_native
                "excessive_resource" -> R.string.component_diag_resources
                "initialization_failure" -> R.string.component_diag_start
                "freezer" -> R.string.component_diag_frozen
                else -> R.string.component_diag_exit
            })
        },
        kindFrames = { getString(R.string.component_diag_page, it) },
        framesDetail = { frames, slow, hangs ->
            buildList {
                add(getQuantityString(R.plurals.component_diag_frames, frames.toInt(), frames))
                add(getQuantityString(R.plurals.component_diag_slow_frames, slow.toInt(), slow))
                if (hangs > 0) add(getQuantityString(R.plurals.component_diag_hangs, hangs.toInt(), hangs))
            }.joinToString(", ")
        },
    )
}
