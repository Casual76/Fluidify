package dev.lelonio.square.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationResult
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.lelonio.square.R

private const val SESSION_EXPIRED_GROUP = "web-api-session-expired"
private const val SESSION_EXPIRED_DURATION_MS = 24L * 60L * 60L * 1_000L

/**
 * The one thing an expired Web API session should cost the listener: a tap.
 *
 * Spotify's own application, the one search and the home feed are metered
 * against, holds a token that lapses on its own schedule, and until now the only
 * sign of it was a search that quietly answered nothing and a settings screen
 * the user had to think to open. The client id is already stored and does not
 * expire, so the way back is the same OAuth flow with nothing to type: this says
 * what happened and runs it.
 */
@Composable
fun SessionExpiredNotice(
    visible: Boolean,
    onReconnect: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val notifications = LocalFluidNotificationHostState.current
    val title = stringResource(R.string.web_api_expired_title)
    val body = stringResource(R.string.web_api_expired_body)
    val reconnectLabel = stringResource(R.string.web_api_expired_action)
    val laterLabel = stringResource(R.string.later)
    val currentVisible by rememberUpdatedState(visible)
    val currentReconnect by rememberUpdatedState(onReconnect)
    val currentDismiss by rememberUpdatedState(onDismiss)

    if (notifications != null) {
        var generation by remember { mutableIntStateOf(0) }
        val activeNotice = remember { arrayOfNulls<FluidNotification>(1) }
        LaunchedEffect(visible) {
            if (!visible) {
                activeNotice[0]?.let { current ->
                    if (notifications.updateCurrent(current)) notifications.dismissCurrent()
                }
                activeNotice[0] = null
                return@LaunchedEffect
            }
            generation++
            val notice = FluidNotification(
                id = "$SESSION_EXPIRED_GROUP-$generation",
                title = title,
                message = body,
                tone = FluidNotificationTone.Warning,
                durationMillis = SESSION_EXPIRED_DURATION_MS,
                inlineActions = listOf(
                    FluidNotificationAction(reconnectLabel) { currentReconnect() },
                    FluidNotificationAction(laterLabel) { currentDismiss() },
                ),
                replaceGroup = SESSION_EXPIRED_GROUP,
                placement = FluidNotificationPlacement.Top,
            )
            activeNotice[0] = notice
            val result = notifications.showForResult(notice)
            if (activeNotice[0] === notice) activeNotice[0] = null
            if (result == FluidNotificationResult.Dismissed && currentVisible) {
                currentDismiss()
            }
        }
        DisposableEffect(notifications) {
            onDispose {
                activeNotice[0]?.let { current ->
                    if (notifications.updateCurrent(current)) notifications.dismissCurrent()
                }
                activeNotice[0] = null
            }
        }
        return
    }

    if (visible) {
        FluidInlineMessage(
            title = title,
            message = body,
            tone = FluidTone.Warning,
            action = reconnectLabel,
            onClick = onReconnect,
            onDismiss = onDismiss,
            glass = true,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
    }
}
