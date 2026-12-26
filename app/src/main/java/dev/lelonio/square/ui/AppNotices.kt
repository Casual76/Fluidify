package dev.lelonio.square.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The short messages said from outside the app's tree: the activity (a song that would not start) and
 * the Wrapped saver, which run where the notice host cannot be reached.
 *
 * COMPONENTI.md, «7 Toast di sistema»: they were Android's toasts, a grey pill of the system's in a
 * glass app, read by TalkBack differently from every other message. They go to the app's one notice
 * host now ([NoticeRelay], in the root), **while the app is in front**. Otherwise (the app behind
 * another one, the activity going away, a test with no app) the toast is still the answer: a message
 * is never dropped and never kept for later.
 */
internal object AppNotices {
    private val messages = MutableSharedFlow<Notice>(extraBufferCapacity = 8)

    /** The last toast of each group, so a group said again replaces its toast as it replaces its card. */
    private val toasts = ConcurrentHashMap<String, Toast>()

    /** With [retry], «Try again» is on it. */
    internal class Notice(val text: String, val tone: FluidNotificationTone, val group: String,
        val retry: (() -> Unit)? = null, val retryLabel: String? = null)

    internal val stream get() = messages.asSharedFlow()

    /**
     * Says [text] in the app's notice host if it is listening (the app is in front), or as a toast if not.
     *
     * @param group what a repeat of this message replaces: of default the words themselves, so the same
     *   error said twice is one card, not two in a row.
     * @param toastLength the toast's length, when it comes to that.
     */
    fun say(
        context: Context,
        text: String,
        tone: FluidNotificationTone = FluidNotificationTone.Info,
        group: String = text,
        toastLength: Int = Toast.LENGTH_SHORT,
        retryLabel: String? = null,
        /** What «Try again» does, for something half done. A toast has no button: it says how far it got. */
        retry: (() -> Unit)? = null,
    ) {
        if (messages.subscriptionCount.value > 0 && messages.tryEmit(Notice(text, tone, group, retry, retryLabel))) return
        val toast = Toast.makeText(context.applicationContext, text, toastLength)
        toasts.put(group, toast)?.cancel()
        toast.show()
    }

    /**
     * [say], for a result that comes back from another activity (a file picker, ricontrollo, minore): the result is
     * handed over before the activity is resumed and has its window's focus again, when the relay is not listening
     * yet, and it went to the toast with the app about to be in front. Waits a moment ([ReturnMillis]) for the
     * relay; past that it is the toast, as for any message said with the app behind.
     */
    suspend fun sayOnReturn(
        context: Context,
        text: String,
        tone: FluidNotificationTone = FluidNotificationTone.Info,
        group: String = text,
        stillCurrent: () -> Boolean = { true },
    ) {
        awaitReturn()
        if (stillCurrent()) say(context, text, tone, group)
    }

    /** A caller offering an account action must recheck its owner after this wait. */
    internal suspend fun awaitReturn() {
        withTimeoutOrNull(ReturnMillis) { messages.subscriptionCount.first { it > 0 } }
    }

    /** How long a result from another activity waits for the app to be in front before it is a toast. */
    internal const val ReturnMillis = 1_500L

    /**
     * One of the app's notices: the sentence **once**, as the text, with no title (revisione, grave 3).
     *
     * The messages that were toasts are one sentence. Handed over as both the title and the text, the card
     * drew it twice and TalkBack read it twice; the engine's own presets (`FluidNotification.result`) leave
     * the title empty when it would repeat the text, and so does this.
     *
     * @param group a repeat with the same group takes the place of this card, on screen or waiting.
     */
    fun notification(
        text: String,
        tone: FluidNotificationTone,
        group: String?,
        id: String = "app-notice-" + java.util.UUID.randomUUID(),
    ): FluidNotification = FluidNotification(
        id = id,
        title = "",
        message = text,
        tone = tone,
        replaceGroup = group,
    )
}

/**
 * Hands [AppNotices] to the root's notice host, while the activity is in front.
 *
 * - **Only while RESUMED** (revisione, grave 4). The root is composed for as long as the activity exists,
 *   stopped behind another app included, and a relay listening all that time took the message from the
 *   toast and gave it to a host that cannot show it: it came up later, old, when the app was opened again.
 *   Paused, the relay stops listening and [AppNotices.say] falls back to the toast.
 * - **And only while the window has the focus** (ricontrollo, medio): the condition of the host itself
 *   (`FluidNotificationHost` counts a card's time only when RESUMED and focused). In split screen with the
 *   focus on the other app, or under the shade, a dialog of the system or picture-in-picture, the activity
 *   stays RESUMED: the card went to a host whose clock does not run, stayed on screen and held every card
 *   after it. Without the focus it is the toast.
 * - **Never waiting for a card.** The host's `show` answers when the card is on screen, which for the
 *   second message is after the first one has gone. Waiting for it held every other message behind the
 *   first, and past the buffer they turned into toasts with the app open. Each message is handed over in
 *   a coroutine of its own, in the effect's scope (a card handed over just before a pause is not lost: the
 *   host shows it when the app is back).
 * - **A repeat replaces.** Each message's group is its own ([AppNotices.say]), so an error said again
 *   takes the place of the one before instead of queueing behind it.
 */
@Composable
internal fun NoticeRelay(notifications: FluidNotificationHostState) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = LocalWindowInfo.current
    val context by rememberUpdatedState(LocalContext.current)
    LaunchedEffect(notifications, lifecycle, window) {
        val handing = this
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { window.isWindowFocused }.collectLatest { focused ->
                if (!focused) return@collectLatest
                AppNotices.stream.collect { notice ->
                    handing.launch {
                        val group = "app-notice:" + notice.group
                        if (notice.retry == null) notifications.show(AppNotices.notification(notice.text, notice.tone, group))
                        else if (notice.retryLabel != null) {
                            if (notifications.offer(notice.text, notice.retryLabel, notice.tone, group)) notice.retry()
                        } else if (notifications.offerRetry(context, notice.text, group)) notice.retry()
                    }
                }
            }
        }
    }
}
