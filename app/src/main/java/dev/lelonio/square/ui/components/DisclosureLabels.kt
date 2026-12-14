package dev.lelonio.square.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureLabels
import dev.lelonio.square.R

/**
 * What TalkBack says for a `FluidDisclosureGroup`, in the app's eight languages.
 *
 * The engine's own words speak Italian or English and follow the phone, not the app: with the app
 * in German a section read "Expanded" and "Collapse". These follow the app's language, like every
 * other word on screen. [expand] and [collapse] can be more precise than the generic pair where
 * the app already says what opens ("Show details").
 */
@Composable
fun appDisclosureLabels(
    expand: String = stringResource(R.string.disclosure_expand),
    collapse: String = stringResource(R.string.disclosure_collapse),
): FluidDisclosureLabels {
    val expanded = stringResource(R.string.disclosure_expanded)
    val collapsed = stringResource(R.string.disclosure_collapsed)
    return remember(expanded, collapsed, expand, collapse) {
        FluidDisclosureLabels(
            expanded = expanded,
            collapsed = collapsed,
            expand = expand,
            collapse = collapse,
        )
    }
}
