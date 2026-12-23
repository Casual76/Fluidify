// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.WarningCircle
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidEmptyStateDefaults
import dev.lelonio.square.R

/**
 * What a page says where its list would be: nothing here, nothing found, it could not be read.
 *
 * One shape for all of them, on every page (G1-34): a symbol, a sentence, a second one when there is a why, and one
 * button when something can be done. There were five, and «Retry» was a word, a pane of glass, a solid button or one
 * as wide as the page, depending on which list had failed.
 */
@Composable
internal fun PageMessage(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    detail: String? = null,
    /** The way on, when there is one. */
    action: String? = null,
    onAction: () -> Unit = {},
    /** A way out of it, quieter and under the first: the whole of the page instead of this part of it. */
    other: String? = null,
    onOther: () -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().heightIn(min = 220.dp).padding(horizontal = PageMargin + 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FluidEmptyState(title = title, detail = detail) {
            FluidIcon(imageVector = icon, contentDescription = null, size = FluidEmptyStateDefaults.IconSize)
        }
        if (action != null) {
            // The message's own button of the engine takes the finger from the list it stands in.
            FluidButton(text = action, onClick = onAction, style = FluidButtonStyle.Tinted, grip = FluidPressGrip.YieldsToScroll)
        }
        if (other != null) {
            FluidButton(text = other, onClick = onOther, style = FluidButtonStyle.Plain, grip = FluidPressGrip.YieldsToScroll,
                modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/**
 * The same, for a whole page that could not be read: Home and the library while nothing of theirs is there (A1). They
 * had a small grey line, a large button of glass and no symbol, next to three pages that say it like this.
 *
 * With no account the way on is the way in, not another try (CA-1); and the settings are always there under it, since
 * these two pages have no bar until they have been read.
 */
@Composable
internal fun PageFailure(
    message: String,
    signedIn: Boolean,
    onRetry: () -> Unit,
    onLogIn: () -> Unit,
    onSettings: () -> Unit,
    /** What would mend it better than another try, when there is such a thing: its word, and what it does. */
    remedy: Pair<String, () -> Unit>? = null,
) =
    PageMessage(
        title = message,
        icon = PhosphorIcons.Regular.WarningCircle,
        action = remedy?.first ?: stringResource(if (signedIn) R.string.retry else R.string.log_in_with_spotify),
        onAction = remedy?.second ?: if (signedIn) onRetry else onLogIn,
        other = stringResource(R.string.settings),
        onOther = onSettings,
    )
