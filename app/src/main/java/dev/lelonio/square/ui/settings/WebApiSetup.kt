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
) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.wf_i10_web_api_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(
            stringResource(R.string.wf_i10_web_api_explainer),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )

        Text(
            stringResource(R.string.redirect_uri_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 18.dp),
        )
        Row(
            Modifier.padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                state.redirectUri,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            // The account group and the setup sheet already provide the glass. In Search these rows
            // stand on the page itself, so the button keeps its own.
            val buttonStyle = if (LocalFluidCanvasIsGlass.current) FluidGlassButtonStyle.Glass(FluidGlass.Identity)
                else LocalFluidGlassButtonStyle.current
            CompositionLocalProvider(LocalFluidGlassButtonStyle provides buttonStyle) {
                FluidCopyButton(
                    text = { state.redirectUri },
                    label = stringResource(R.string.copy),
                    expireAfter = null,
                    backdrop = LocalFluidCanvasBackdrop.current ?: currentGlassBackdrop(),
                )
            }
        }

        WebApiSetupInline(state, onClientIdChange, onConnect, onCancel)

    }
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
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    Column {
        Text(
            stringResource(R.string.wf_i10_same_account),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        FluidButton(
            text = stringResource(R.string.wf_i10_open_dashboard),
            onClick = {
                // A real setup destination from every entry, including an artist result.
                uriHandler.openUri("https://developer.spotify.com/dashboard")
            },
            style = FluidButtonStyle.Plain,
        )
        FluidTextField(
            value = state.clientId,
            onValueChange = onClientIdChange,
            label = stringResource(R.string.client_id),
            singleLine = true,
            enabled = !state.connecting,
            glass = false,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
                .fluidNotificationFocusedField(),
        )

        if (!state.connected) {
            Text(
                stringResource(R.string.spotify_login_browser_hint),
                style = MaterialTheme.typography.bodySmall,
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
            FluidButton(
                text = stringResource(R.string.wf_i10_cancel_wait),
                onClick = onCancel,
                style = FluidButtonStyle.Plain,
            )
        }
    }
}
