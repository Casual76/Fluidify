package dev.lelonio.square.playback

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** How a request ended, for whoever still has to say something of it. */
internal enum class I06Outcome {
    /** It ran, or its failure has been said. */
    DONE,
    /** It never ran, and nobody has been told: the app went behind another one, or the account changed. */
    UNSENT,
    /** It was cut while it ran. */
    STOPPED,
    /** Another selection took its place. */
    SUPERSEDED,
}

/** Main-thread ingress. A new selection supersedes pending work; additions after it stay FIFO. */
internal class I06PlaybackIntents<Owner : Any, Controller : Any>(
    private val scope: CoroutineScope,
    private val isOwnerCurrent: (Owner) -> Boolean,
    private val onFailure: (Throwable) -> Unit,
    private val connectionTimeoutMs: Long = 4_000L,
) {
    private class Request<O, C>(val owner: O, val lifetime: Long, val selection: Long,
        val onFinished: (I06Outcome) -> Unit, val apply: suspend (C, () -> Boolean) -> Unit)
    private val pending = ArrayDeque<Request<Owner, Controller>>()
    private var ready = CompletableDeferred<Controller?>()
    private var active = true // onCreate intents may precede onStart; execution still waits for connect.
    private var lifetime = 0L
    private var selection = 0L
    private var worker: Job? = null

    fun start() {
        if (active) return
        active = true
        ready = CompletableDeferred()
    }

    /** A new user attempt may recover a failed/disconnected binding; never replay an expired tap. */
    fun connecting() { if (active && ready.isCompleted) ready = CompletableDeferred() }
    fun connected(controller: Controller?) { if (active) ready.complete(controller) }

    fun stop() {
        active = false
        lifetime++
        discardPending()
        ready.complete(null)
        worker?.cancel()
        worker = null
    }

    fun submit(owner: Owner, replacesQueue: Boolean = false, onFinished: (I06Outcome) -> Unit = {},
        apply: suspend (Controller, () -> Boolean) -> Unit) {
        if (!active || !isOwnerCurrent(owner)) {
            onFinished(I06Outcome.UNSENT)
            return
        }
        if (replacesQueue) {
            selection++
            discardPending()
            worker?.cancel()
            worker = null
        }
        pending.addLast(Request(owner, lifetime, selection, onFinished, apply))
        drain()
    }

    private fun discardPending() {
        while (pending.isNotEmpty()) pending.removeFirst().let { it.onFinished(outcome(it, I06Outcome.UNSENT)) }
    }

    private fun outcome(request: Request<Owner, Controller>, reached: I06Outcome) =
        if (request.selection != selection) I06Outcome.SUPERSEDED else reached

    private fun drain() {
        if (worker != null) return
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                while (pending.isNotEmpty()) {
                    val request = pending.removeFirst()
                    val current = {
                        active && request.lifetime == lifetime && request.selection == selection &&
                            isOwnerCurrent(request.owner)
                    }
                    var reached = I06Outcome.UNSENT
                    fun failed(failure: Throwable) {
                        if (!current()) return
                        onFailure(failure)
                        reached = I06Outcome.DONE
                    }
                    try {
                        val controller = withTimeoutOrNull(connectionTimeoutMs) { ready.await() }
                        if (!current()) continue
                        if (controller == null) failed(IllegalStateException("Playback connection unavailable"))
                        else {
                            reached = I06Outcome.STOPPED
                            request.apply(controller, current)
                            reached = I06Outcome.DONE
                        }
                    } catch (cancelled: CancellationException) {
                        currentCoroutineContext().ensureActive()
                        if (!active || request.lifetime != lifetime) throw cancelled
                        // An account/selection revocation is not a request to replay on the next owner.
                        failed(cancelled)
                    } catch (failure: Exception) {
                        failed(failure)
                    } finally {
                        request.onFinished(outcome(request, reached))
                    }
                }
            } finally {
                if (worker === currentCoroutineContext()[Job]) worker = null
            }
        }
        worker = job
        job.start()
    }
}
