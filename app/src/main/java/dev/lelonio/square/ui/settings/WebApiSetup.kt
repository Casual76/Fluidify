package dev.lelonio.square.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCopyButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidNotificationFocusedField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButtonDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.antigravity.fluidengine.ui.theme.FluidListGroup

/**
 * Optional registered application used by the existing artist and personal-data readers.
 * Gateway search also works without it. The actual prerequisite is reachable from
 * Home filters and artist navigation, with the registered redirect shown verbatim.
 */
@Composable
internal fun WebApiSetup(
    state: MainViewModel.WebApiState,
    onClientIdChange: (String) -> Unit,
    onConnect: () -> Unit,
    onCancel: () -> Unit = {},
    /** Off where a title just above has said it already. */
    titled: Boolean = true,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        if (titled) Text(
            stringResource(R.string.wf_i10_web_api_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
        )
        Text(
            stringResource(R.string.wf_i10_web_api_explainer),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text(
            stringResource(R.string.redirect_uri_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 18.dp),
        )
        AddressToCopy(state.redirectUri, Modifier.padding(top = 10.dp))

        WebApiSetupInline(state, onClientIdChange, onConnect, onCancel)

    }
}

/**
 * The address Spotify has to be given, to the letter, with the button that copies it: one piece for the
 * settings and for the guide, which showed it in a box here and as bare text there (G3-32).
 */
@Composable
internal fun AddressToCopy(address: String, modifier: Modifier = Modifier) {
    val box = modifier
        .fillMaxWidth()
        .clip(ContinuousCornerShape(FluidRadius.Control))
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
    val copy = @Composable {
        // The box is the button's ground wherever this stands: in the guide it had a white capsule of its own (G3-32).
        CompositionLocalProvider(LocalFluidGlassButtonStyle provides FluidGlassButtonStyle.Glass(FluidGlass.Identity)) {
            FluidCopyButton(
                text = { address },
                label = stringResource(R.string.copy),
                expireAfter = null,
                backdrop = LocalFluidCanvasBackdrop.current ?: currentGlassBackdrop(),
            )
        }
    }
    val words = @Composable { m: Modifier -> Text(address, style = MaterialTheme.typography.titleSmall, modifier = m) }
    // Beside the button the address would be a column of a few letters at the largest sizes.
    if (LocalDensity.current.fontScale >= 1.3f) Column(
        box.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        words(Modifier.fillMaxWidth())
        copy()
    } else Row(
        box.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        words(Modifier.weight(1f))
        copy()
    }
}

/**
 * The way to Spotify's site for developers: one row for the settings and for the guide, which called it by two
 * names and drew it in two ways (M-5). In a group it has the box of [AddressToCopy], since a glass on a glass is
 * not a thing; on the page it is a group of its own.
 */
@Composable
internal fun DashboardLink(modifier: Modifier = Modifier) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    val row = @Composable {
        ActionRow(stringResource(R.string.wf_i10_open_dashboard), subtitle = DASHBOARD_URL.removePrefix("https://"),
            leaves = true) { runCatching { uri.openUri(DASHBOARD_URL) } }
    }
    if (LocalFluidCanvasIsGlass.current) Column(modifier.fillMaxWidth().clip(ContinuousCornerShape(FluidRadius.Control))
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))) { row() }
    else FluidListGroup(modifier, glass = true) { row() }
}

private const val DASHBOARD_URL = "https://developer.spotify.com/dashboard"

/** A text button whose words, and not whose invisible capsule, stand on the column's edge (G3b-07). */
@Composable
internal fun EdgeButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FluidButton(
        text = text,
        onClick = onClick,
        style = FluidButtonStyle.Plain,
        modifier = modifier.offset(x = -FluidButtonDefaults.horizontalPadding(FluidButtonSize.Medium)),
        size = FluidButtonSize.Medium,
    )
}

/**
 * Just the field and the button.
 *
 * Split out for the welcome tutorial, which has already spent two screens
 * explaining why this is needed and where the id comes from, and would
 * otherwise say all of it twice on the screen that asks for it.
 */
@Composable
internal fun WebApiSetupInline(
    state: MainViewModel.WebApiState,
    onClientIdChange: (String) -> Unit,
    onConnect: () -> Unit,
    onCancel: () -> Unit = {},
) {
    Column {
        Text(
            stringResource(R.string.wf_i10_same_account),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        // A real setup destination from every entry, including an artist result.
        DashboardLink(Modifier.padding(top = 10.dp))
        FluidTextField(
            value = state.clientId,
            onValueChange = onClientIdChange,
            label = stringResource(R.string.client_id),
            singleLine = true,
            enabled = !state.connecting,
            glass = false,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .fluidNotificationFocusedField(),
        )

        if (!state.connected) {
            Text(
                stringResource(R.string.spotify_login_browser_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        if (state.error != null) {
            Text(
                state.error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        FluidButton(
            text = stringResource(R.string.connect),
            onClick = onConnect,
            style = FluidButtonStyle.Filled,
            size = FluidButtonSize.Large,
            // Only `loading`: it already keeps the button from starting twice, and
            // `enabled = false` on top veiled it at 40 %, so it looked switched off.
            loading = state.connecting,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (state.connecting) {
            EdgeButton(text = stringResource(R.string.wf_i10_cancel_wait), onClick = onCancel)
        }
    }
}
