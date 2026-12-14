package dev.lelonio.square.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationResult
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.lelonio.square.R
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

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
 * others. Swiping it away is «Later».
 *
 * After the review (medio, SessionNotice): the card follows [expired] both ways.
 * - **Back in** (or asked for later from elsewhere): the card goes, whether it is on screen or still
 *   waiting for its turn behind another notice. It used to stay, offering «Reconnect» to a session that
 *   was fine.
 * - **Left unanswered**: the engine's card cannot stay until it is answered (a bozza for the engine asks
 *   for that), so after its minute it comes back a little later, for as long as the session stays
 *   expired. It used to go for good, and search answered nothing with no word why.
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
    val card = remember(title, body, reconnect, later) {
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
        )
    }
    // Outlives the effect below: when [expired] turns false, the card still on its way (on screen or
    // queued) is this one, and the effect for `false` takes it away.
    val scope = rememberCoroutineScope()
    val shown = remember { arrayOfNulls<Deferred<FluidNotificationResult>>(1) }
    LaunchedEffect(expired, card) {
        if (!expired) {
            val showing = shown[0]?.takeIf { it.isActive } ?: return@LaunchedEffect
            // The same id joins the card already handed over (no second card) and answers once it is on
            // screen; then it is the current one, and it goes.
            notifications.show(card)
            if (showing.isActive && notifications.updateCurrent(card)) notifications.dismissCurrent()
            return@LaunchedEffect
        }
        while (true) {
            val result = scope.async { notifications.showForResult(card) }.also { shown[0] = it }.await()
            when (result) {
                // Unanswered: said again in a while, for as long as the session stays expired.
                FluidNotificationResult.TimedOut -> delay(SessionNoticeAgainMillis)
                // Swiped away: «Later».
                FluidNotificationResult.Dismissed -> { currentDismiss(); return@LaunchedEffect }
                // An action ran its own callback; a replacement or a refusal is somebody else's card.
                else -> return@LaunchedEffect
            }
        }
    }
}

private const val SessionNoticeId = "web-api-session-expired"

/** Long enough to be found after looking away; the old notice stayed until it was answered. */
private const val SessionNoticeMillis = 60_000L

/** How long an unanswered card waits before it is said again, while the session is still expired. */
internal const val SessionNoticeAgainMillis = 120_000L
