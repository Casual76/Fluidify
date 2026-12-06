package dev.lelonio.square.ui.settings

import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.fluidNotificationFocusedField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.GlassButton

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
    val clipboard = LocalClipboardManager.current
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
            TextButton(onClick = { clipboard.setText(AnnotatedString(state.redirectUri)) }) {
                Text(stringResource(R.string.copy))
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
        TextButton(onClick = {
            // A real setup destination from every entry, including an artist result.
            uriHandler.openUri("https://developer.spotify.com/dashboard")
        }) { Text(stringResource(R.string.wf_i10_open_dashboard)) }
        OutlinedTextField(
            value = state.clientId,
            onValueChange = onClientIdChange,
            label = { Text(stringResource(R.string.client_id)) },
            singleLine = true,
            enabled = !state.connecting,
            shape = ContinuousCornerShape(16.dp),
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

        GlassButton(
            onClick = { if (!state.connecting) onConnect() },
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 16.dp)
                .height(50.dp),
        ) {
            if (state.connecting) {
                FluidSpinner(size = 18.dp, color = MaterialTheme.colorScheme.onPrimary)
            } else {
                Text(stringResource(R.string.connect), style = MaterialTheme.typography.titleMedium)
            }
        }
        if (state.connecting) {
            dev.antigravity.fluidengine.ui.fluid.FluidButton(
                text = stringResource(R.string.wf_i10_cancel_wait), onClick = onCancel,
                style = dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle.Plain,
            )
        }
    }
}
