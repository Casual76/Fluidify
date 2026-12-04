package dev.lelonio.square.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsLabels
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackHost
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabelResources
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabels
import dev.antigravity.fluidengine.feedback.fluidFeedbackLabels
import dev.antigravity.fluidengine.feedback.rememberFluidFeedbackState
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareLabels
import dev.lelonio.square.R

@Composable
internal fun FluidifyProblemReportHost(lab: FluidLab? = null, content: @Composable () -> Unit) {
    val appName = stringResource(R.string.app_name)
    val config = remember(appName) { FluidFeedbackConfig(appName) }
    FluidFeedbackHost(
        rememberFluidFeedbackState(config, lab = lab),
        labels = problemReportLabels(),
        shareLabels = fluidifyShareLabels(),
        content = content,
    )
}

/**
 * «Report a problem» in the app's languages (engine F8.98): the words the sheet shows come from
 * `strings_feedback.xml`. The report's own words (the README in the ZIP) stay the engine's, Italian
 * or English, which is what the developer reads. Passed both to the host and to the settings row.
 */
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
)

@Composable
internal fun problemReportLabels(): FluidFeedbackLabels = fluidFeedbackLabels(ProblemReportWords)

/**
 * The words of the engine's Share sheet in the app's languages: the sheet has no resource form
 * yet (engine F8.98), so each word is given here. Used after «Report a problem» and by the
 * Wrapped's «Share this story».
 */
@Composable
internal fun fluidifyShareLabels(): FluidShareLabels = FluidShareLabels.of(fluidLanguage()).copy(
    copy = stringResource(R.string.share_copy),
    copied = stringResource(R.string.share_copied),
    saveToFiles = stringResource(R.string.share_save_to_files),
    saved = stringResource(R.string.share_saved),
    saveFailed = stringResource(R.string.share_save_failed),
    showQr = stringResource(R.string.share_show_qr),
    print = stringResource(R.string.share_print),
    moreApps = stringResource(R.string.share_more_apps),
    more = stringResource(R.string.share_more),
    close = stringResource(R.string.share_close),
    done = stringResource(R.string.share_done),
    qrHint = stringResource(R.string.share_qr_hint),
    qrDescription = stringResource(R.string.share_qr_description),
    previewOf = stringResource(R.string.share_preview_of),
    text = stringResource(R.string.share_text),
    image = stringResource(R.string.share_image),
    pdf = stringResource(R.string.share_pdf),
    video = stringResource(R.string.share_video),
    audio = stringResource(R.string.share_audio),
    file = stringResource(R.string.share_file),
    photos = stringResource(R.string.share_photos),
    items = stringResource(R.string.share_items),
    chooserTitle = stringResource(R.string.share_chooser_title),
    options = stringResource(R.string.share_options),
    preparingFile = stringResource(R.string.share_preparing_file),
    fileMissing = stringResource(R.string.share_file_missing),
    fileUnreadable = stringResource(R.string.share_file_unreadable),
    fileTooLarge = stringResource(R.string.share_file_too_large),
    fileNoSpace = stringResource(R.string.share_file_no_space),
    saving = stringResource(R.string.share_saving),
)

@Composable
internal fun localDiagnosticsLabels(): FluidDiagnosticsLabels =
    FluidDiagnosticsLabels.of(fluidLanguage()).copy(
        settingTitle = stringResource(R.string.diagnostics_local_title),
        settingSubtitle = stringResource(R.string.diagnostics_local_subtitle),
        settingFootnote = stringResource(R.string.diagnostics_local_on),
        notSharedFootnote = stringResource(R.string.diagnostics_local_off),
        emptyTitle = stringResource(R.string.diagnostics_local_empty),
        emptyDetail = stringResource(R.string.diagnostics_local_empty_detail),
    )
