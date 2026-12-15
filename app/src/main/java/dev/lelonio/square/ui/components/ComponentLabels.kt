// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import dev.antigravity.fluidengine.account.ui.PampaAccountLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidConnectionLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidFirstUseLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSpecialFieldLabels
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionWords
import dev.antigravity.fluidengine.ui.fluid.action.LocalFluidActionLabels
import dev.antigravity.fluidengine.ui.fluid.activity.LocalFluidActivityLabels
import dev.lelonio.square.R

/** Keep formatters on the activity's resources, including the language override before Android 13. */
@Composable
internal fun <T> rememberAppWords(build: Resources.() -> T): T {
    val resources = LocalResources.current
    return remember(resources, LocalConfiguration.current) { resources.build() }
}

@Composable
internal fun appAccountLabels() = rememberAppWords {
    PampaAccountLabels(
        title = getString(R.string.component_account),
        noStore = getString(R.string.component_account_store),
        storeTooOld = getString(R.string.component_account_update),
        signedOut = getString(R.string.component_account_sign_in),
        signedIn = getString(R.string.component_account),
        recoverySession = getString(R.string.component_account_recovery),
    )
}

/**
 * FY-80. R38 already reads FluidLabels (including share sheets, content states and search)
 * from Android resources. Supply the separate Kotlin defaults used by Fluidify here, above
 * both the screens and the modal host that draws their sheets.
 */
@Composable
internal fun AppComponentLabels(content: @Composable () -> Unit) {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val common = LocalFluidLabels.current
    val firstUse = LocalFluidFirstUseLabels.current
    val activity = LocalFluidActivityLabels.current
    val action = LocalFluidActionLabels.current
    val fields = LocalFluidSpecialFieldLabels.current
    val connection = LocalFluidConnectionLabels.current
    val guide = remember(resources, configuration, firstUse) {
        firstUse.copy(
            continueLabel = resources.getString(R.string.batch_continue),
            stepPosition = { page, count -> resources.getString(R.string.component_step, page, count) },
            stepRequired = resources.getString(R.string.component_step_required),
        )
    }
    val pill = remember(resources, configuration, activity, common) {
        activity.copy(
            cancel = resources.getString(R.string.cancel),
            open = resources.getString(R.string.component_activity_open),
            paused = resources.getString(R.string.wrapped_paused),
            succeeded = common.contentStates.retried,
            failed = common.fileFailed,
            showDetails = resources.getString(R.string.listening_stats_show_details),
            alsoRunning = resources.getString(R.string.component_activity_more),
            others = { resources.getQuantityString(R.plurals.component_activity_others, it, it) },
        )
    }
    val clipboard = remember(resources, configuration, fields, common) {
        fields.copy(copy = resources.getString(R.string.copy), copied = common.viewer.share.copied)
    }
    val actions = remember(resources, configuration, action, clipboard, pill) {
        action.copy(
            copy = FluidActionWords(
                idle = clipboard.copy,
                working = resources.getString(R.string.component_copying),
                succeeded = clipboard.copied,
                failed = resources.getString(R.string.component_copy_failed),
                cancelled = resources.getString(R.string.component_copy_cancelled),
                paused = pill.paused,
            ),
            // FluidDropletActionButton uses Send for its fallback state descriptions.
            send = FluidActionWords(
                idle = resources.getString(R.string.component_send),
                working = resources.getString(R.string.component_sending),
                succeeded = resources.getString(R.string.component_sent),
                failed = resources.getString(R.string.component_send_failed),
                cancelled = resources.getString(R.string.component_send_cancelled),
                paused = pill.paused,
            ),
        )
    }
    // The update prompt and the settings row can both explain a delayed large download.
    val network = remember(resources, configuration, connection) {
        connection.copy(
            conditions = connection.conditions.copy(
                roaming = resources.getString(R.string.component_roaming),
                metered = resources.getString(R.string.component_metered),
                dataSaver = resources.getString(R.string.component_data_saver),
                lowData = resources.getString(R.string.component_low_data),
                powerSave = resources.getString(R.string.component_power_save),
                hot = resources.getString(R.string.component_hot),
            ),
        )
    }
    CompositionLocalProvider(
        LocalFluidFirstUseLabels provides guide,
        LocalFluidActivityLabels provides pill,
        LocalFluidActionLabels provides actions,
        LocalFluidSpecialFieldLabels provides clipboard,
        LocalFluidConnectionLabels provides network,
        content = content,
    )
}
