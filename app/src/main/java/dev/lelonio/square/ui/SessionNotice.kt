package dev.lelonio.square.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationResult
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.lelonio.square.R

/**
 * The one thing an expired Web API session should cost the listener: a tap.
 *
 * Spotify's own application, the one search and the home feed are metered against, holds a token that
 * lapses on its own schedule, and until now the only sign of it was a search that quietly answered
 * nothing and a settings screen the user had to think to open. The client id is already stored and
 * does not expire, so the way back is the same OAuth flow with nothing to type: this says what happened
 * and runs it.
 *
 * The engine's notice now (COMPONENTI.md, «SessionExpiredNotice»): it was a pane of the app's own glass
 * (`GlassSurface`) with two words drawn as links. The card is the one every message of the app uses,
 * with «Reconnect» and «Later» as its two actions in line, near the thumb, and TalkBack reads it like the
 * others. Swiping it away is «Later»; letting it time out leaves the session marked expired, as it is.
 */
@Composable
fun SessionExpiredNotice(
    expired: Boolean,
    notifications: FluidNotificationHostState,
    onReconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = stringResource(R.string.web_api_expired_title)
    val body = stringResource(R.string.web_api_expired_body)
    val reconnect = stringResource(R.string.web_api_expired_action)
    val later = stringResource(R.string.later)
    val currentReconnect by rememberUpdatedState(onReconnect)
    val currentDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(expired) {
        if (!expired) return@LaunchedEffect
        val result = notifications.showForResult(
            FluidNotification(
                id = SessionNoticeId,
                title = title,
                message = body,
                tone = FluidNotificationTone.Warning,
                durationMillis = SessionNoticeMillis,
                inlineActions = listOf(
                    FluidNotificationAction(reconnect, { currentReconnect() }),
                    FluidNotificationAction(later, { currentDismiss() }),
                ),
                replaceGroup = SessionNoticeId,
            ),
        )
        if (result == FluidNotificationResult.Dismissed) currentDismiss()
    }
}

private const val SessionNoticeId = "web-api-session-expired"

/** Long enough to be found after looking away; the old notice stayed until it was answered. */
private const val SessionNoticeMillis = 60_000L
