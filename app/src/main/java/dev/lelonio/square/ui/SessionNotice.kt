package dev.lelonio.square.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationDelivery
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationResult
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.lelonio.square.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

/** Shared by the watch notice and Account settings. Only an explicit sign-out leaves this account. */
@Composable
internal fun OtherSpotifyAccountAlert(viewModel: MainViewModel) {
    val asked by viewModel.otherAccount.collectAsStateWithLifecycle()
    val question = stringResource(R.string.spotify_other_account_question)
    val what = stringResource(R.string.log_out_keeps)
    val cancel = stringResource(R.string.cancel)
    val leave = stringResource(R.string.log_out)
    FluidAlert(
        item = asked,
        onDismissRequest = viewModel::cancelRenewal,
        title = { question },
        message = { what },
        actions = { item -> listOf(
            FluidAlertAction(cancel, viewModel::cancelRenewal),
            FluidAlertAction(leave, { viewModel.confirmSignOut(item) }, FluidAlertAction.Emphasis.Destructive),
        ) },
    )
}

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
 * - **Back in** (or asked for later from elsewhere, or the guide on screen): the card goes. It used to
 *   stay, offering «Reconnect» to a session that was fine.
 * - **Left unanswered**: the engine's card cannot stay until it is answered (a bozza for the engine asks
 *   for that), so after its minute it comes back a little later, for as long as the session stays
 *   expired. It used to go for good, and search answered nothing with no word why.
 *
 * After the re-check (medio): the card is taken away without handing it over again. Closing it used to
 * call `show(card)` to find it, and that could hand over a new card of a minute to a session already
 * back, when the old one had just left the queue. Now each card is followed from the moment it is handed
 * over ([Handed]): on screen it is closed at once; still waiting behind another notice, it is closed the
 * moment its turn comes (the engine has no way to take a card out of its queue: a `cancel(id)` is asked of
 * it, and until then that card shows for the instant of its entrance). Nothing new is ever handed over for
 * a session that is back.
 *
 * After the final check (minore): a card the app has just taken away is not «Later». Closed by the app, the card
 * stays in the host's hands until its exit is over (about 300 ms, and paused with the app behind): a session
 * expired again in that moment joined that very card, found it already answered `Dismissed` and called «Later»
 * (or, answered with an action, ended without a card). Now a card joined already answered, or one the app is
 * closing, is never taken for the listener's answer: the card is handed over again once the old one has left.
 */
@Composable
fun SessionExpiredNotice(
    expired: Boolean,
    notifications: FluidNotificationHostState,
    onReconnect: () -> Unit,
    onDismiss: () -> Unit,
    /** Why the key is not used, when it has not expired: it is another account's, or nobody could say whose. */
    reason: String? = null,
) {
    val title = stringResource(if (reason == null) R.string.web_api_expired_title else R.string.web_api)
    val body = reason ?: stringResource(R.string.web_api_expired_body)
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
    val handed = remember { arrayOfNulls<Handed>(1) }
    LaunchedEffect(expired, card) {
        if (!expired) {
            val last = handed[0]?.takeIf { !it.result.isCompleted } ?: return@LaunchedEffect
            // On screen: it goes now.
            if (notifications.updateCurrent(card)) {
                last.closedByApp = true
                notifications.dismissCurrent()
                return@LaunchedEffect
            }
            // Waiting for its turn: it goes as soon as it has one. `presented` is the wait joined when this
            // card was handed over, so it can only ever answer for this card, never hand over a new one.
            if (last.presented.await() == FluidNotificationDelivery.Presented &&
                !last.result.isCompleted && notifications.updateCurrent(card)
            ) {
                last.closedByApp = true
                notifications.dismissCurrent()
            }
            return@LaunchedEffect
        }
        while (true) {
            val before = handed[0]
            val next = Handed.of(scope, notifications, card)
            // The card the app is taking away, joined again (the host joins a card with the same id until its exit
            // is over): answered before it was handed over, or closed by the app and not answered yet. Its answer
            // is not the listener's: wait for it to leave and hand over a new one.
            next.closedByApp = next.result.isCompleted || (before?.closedByApp == true && !before.result.isCompleted)
            handed[0] = next
            val result = next.result.await()
            // A refusal is no card at all (it answers at once too): not waited out.
            if (next.closedByApp && result != FluidNotificationResult.Rejected) {
                delay(SessionNoticeRetakeMillis)
                continue
            }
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

/**
 * One card handed over to the host, followed from that moment: its outcome, and when it came on screen.
 *
 * The two waits are joined in that order, in the same turn of the main thread: the first hands the card over,
 * the second joins the very same card (the host joins a card with the same id while it is queued or on
 * screen), so neither can ever be a card of its own.
 */
private class Handed(
    val result: Deferred<FluidNotificationResult>,
    val presented: Deferred<FluidNotificationDelivery>,
) {
    /**
     * The app closed this card (the session was back), or this is that card joined again on its way out: its
     * `Dismissed` is the app's, never «Later». Read and written on the main thread only.
     */
    var closedByApp = false

    companion object {
        fun of(scope: CoroutineScope, notifications: FluidNotificationHostState, card: FluidNotification): Handed {
            val result = scope.async(start = CoroutineStart.UNDISPATCHED) { notifications.showForResult(card) }
            val presented = scope.async(start = CoroutineStart.UNDISPATCHED) { notifications.show(card) }
            return Handed(result, presented)
        }
    }
}

/**
 * Whether the expired session's card is wanted now: the session is expired and not being reconnected, and the
 * guide is not on screen (ricontrollo, medio). The notices are drawn above the onboarding since the review, and
 * this tall card at the bottom covered the guide, the very screen that sets up the Web API; the short notices at
 * the top still show there.
 */
internal fun sessionNoticeWanted(expired: Boolean, connecting: Boolean, onboarded: Boolean, guideOpen: Boolean): Boolean =
    expired && !connecting && onboarded && !guideOpen

private const val SessionNoticeId = "web-api-session-expired"

/** Long enough to be found after looking away; the old notice stayed until it was answered. */
private const val SessionNoticeMillis = 60_000L

/** How long an unanswered card waits before it is said again, while the session is still expired. */
internal const val SessionNoticeAgainMillis = 120_000L

/**
 * How often a card joined on its way out is handed over again: the host keeps it until its exit is over, a few
 * frames with the app in front, longer (the exit is paused) with the app behind.
 */
internal const val SessionNoticeRetakeMillis = 250L
