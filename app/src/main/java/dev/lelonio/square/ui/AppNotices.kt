package dev.lelonio.square.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * The short messages said from outside the app's tree: the activity (a song that would not start) and
 * the Wrapped saver, which run where the notice host cannot be reached.
 *
 * COMPONENTI.md, «7 Toast di sistema»: they were Android's toasts, a grey pill of the system's in a
 * glass app, read by TalkBack differently from every other message. They go to the app's one notice
 * host now ([NoticeRelay], in the root). With no host on screen (the activity going away, a test with
 * no app) the toast is still the answer: a message is never dropped.
 */
internal object AppNotices {
    private val messages = MutableSharedFlow<Notice>(extraBufferCapacity = 8)

    internal class Notice(val text: String, val tone: FluidNotificationTone)

    internal val stream get() = messages.asSharedFlow()

    /** Says [text] in the app's notice host if it is listening, or as a toast if not. */
    fun say(context: Context, text: String, tone: FluidNotificationTone = FluidNotificationTone.Info) {
        if (messages.subscriptionCount.value > 0 && messages.tryEmit(Notice(text, tone))) return
        Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show()
    }
}

/** Hands [AppNotices] to the root's notice host, while the root is there. */
@Composable
internal fun NoticeRelay(notifications: FluidNotificationHostState) {
    LaunchedEffect(notifications) {
        AppNotices.stream.collect { notice ->
            notifications.show(
                FluidNotification(
                    id = "app-notice-" + java.util.UUID.randomUUID(),
                    title = notice.text,
                    message = notice.text,
                    tone = notice.tone,
                ),
            )
        }
    }
}
