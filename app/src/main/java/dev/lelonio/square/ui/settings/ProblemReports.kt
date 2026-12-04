package dev.lelonio.square.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsLabels
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackHost
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabels
import dev.antigravity.fluidengine.feedback.rememberFluidFeedbackState
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.lelonio.square.R

@Composable
internal fun FluidifyProblemReportHost(lab: FluidLab? = null, content: @Composable () -> Unit) {
    val appName = stringResource(R.string.app_name)
    val config = remember(appName) { FluidFeedbackConfig(appName) }
    FluidFeedbackHost(
        rememberFluidFeedbackState(config, lab = lab),
        labels = problemReportLabels(),
        content = content,
    )
}

@Composable
internal fun problemReportLabels(): FluidFeedbackLabels =
    FluidFeedbackLabels.of(fluidLanguage()).copy(
        rowSubtitle = stringResource(R.string.feedback_local_subtitle),
        sendFile = stringResource(R.string.feedback_prepare_zip),
        sendFileDetail = stringResource(R.string.feedback_save_or_share),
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
