package dev.pampa.fluidify.wear.link

import dev.pampa.fluidify.wear.protocol.Command
import dev.pampa.fluidify.wear.protocol.CommandAck
import dev.pampa.fluidify.wear.protocol.CommandEnvelope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** One captured intent, awaited at most once. No timeout or null reply authorizes another send. */
class I12CommandRequest internal constructor(
    private val reply: suspend () -> CommandAck?,
    private val admit: (() -> Unit) -> Boolean,
    private val refused: AtomicBoolean = AtomicBoolean(),
) {
    private val started = AtomicBoolean()

    /**
     * The phone answered that its account is not the one this was asked under. True even when [await] gives nothing: the
     * answer of a phone that has just been updated is also what retires that account, and goes with it.
     */
    val accountRefused: Boolean get() = refused.get()

    suspend fun await(): CommandAck? {
        if (!started.compareAndSet(false, true)) return null
        return reply().also { if (it?.error == ACCOUNT_CHANGED) refused.set(true) }
    }

    /** Short, synchronous result publication under the same phone-account authority. */
    fun ifCurrent(effect: () -> Unit): Boolean = admit(effect)
}

/** Shared by all command entry points, including transfers outside the player screen. */
internal object I12CommandTimeouts {
    const val TRANSFER_ACK_MS = 11_000L
    const val WRITE_ACK_MS = 10_000L
    private const val COMMAND_ACK_MS = 10_000L // phone command budget 8 s, listener 9 s
    private const val SLOW_ACK_MS = 12_000L

    fun forCommand(command: Command): Long = when (command) {
        is Command.Transfer -> TRANSFER_ACK_MS // requestHere 7 s, consumer 4 s
        is Command.SetLiked, is Command.AddToPlaylist -> WRITE_ACK_MS
        is Command.PlayContext, is Command.AddToQueue, is Command.StartRadio, is Command.PlayQueueIndex,
        Command.Play, Command.TogglePlay -> SLOW_ACK_MS
        else -> COMMAND_ACK_MS
    }
}

/** A phone's refusal of a request whose session is missing or not its current one. */
internal const val ACCOUNT_CHANGED = "account-changed"

/** Transport-independent part of PhoneLink, so races exercise the production send/ACK path. */
internal class I12CommandDelivery(
    private val accounts: PhoneAccountSession,
    private val ids: AtomicLong,
    private val resolveNode: suspend () -> String?,
    private val transmit: suspend (String, CommandEnvelope, () -> Boolean) -> Boolean,
    /** With no account to ask for: looks for the phone, and waits a moment for it to say whose it is. */
    private val hearAccount: suspend () -> PhoneAccountSession.Scope? = { null },
) {
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<CommandAck>>()

    fun prepare(command: Command, timeoutMs: Long): I12CommandRequest {
        // Capture before discovery and before PhoneRemote launches its app-scope coroutine.
        val account = accounts.capture() ?: return unaddressed(command, timeoutMs)
        val envelope = CommandEnvelope(ids.incrementAndGet(), command, account.session)
        val refused = AtomicBoolean()
        return I12CommandRequest(
            reply = {
                if (!accounts.isCurrent(account)) null
                else deliver(envelope, timeoutMs, refused) { accounts.isCurrent(account) }
            },
            admit = { effect -> accounts.useIfCurrent(account, effect) },
            refused = refused,
        )
    }

    /**
     * Nothing is sent without an account. No screen was showing one when this was asked, so the one the
     * phone says in a moment is the one it was for: it goes then, once. Otherwise the reason is given.
     */
    private fun unaddressed(command: Command, timeoutMs: Long): I12CommandRequest {
        val heard = AtomicReference<PhoneAccountSession.Scope?>()
        val refused = AtomicBoolean()
        return I12CommandRequest(
            reply = {
                withTimeoutOrNull(timeoutMs) {
                    val account = hearAccount()
                    if (account == null) accounts.absence()?.let { CommandAck(0, ok = false, error = it) }
                    else {
                        heard.set(account)
                        deliver(CommandEnvelope(ids.incrementAndGet(), command, account.session), timeoutMs, refused) { accounts.isCurrent(account) }
                    }
                }
            },
            admit = { effect -> accounts.useIfCurrent(heard.get(), effect) },
            refused = refused,
        )
    }

    private suspend fun deliver(envelope: CommandEnvelope, timeoutMs: Long, refused: AtomicBoolean, current: () -> Boolean): CommandAck? {
        val waiter = CompletableDeferred<CommandAck>()
        pending[envelope.id] = waiter
        try {
            // The budget includes discovery and transport, not just the last waiter.await().
            return withTimeoutOrNull(timeoutMs) {
                val node = resolveNode() ?: return@withTimeoutOrNull null
                currentCoroutineContext().ensureActive()
                if (!current() || !transmit(node, envelope, current)) return@withTimeoutOrNull null
                val ack = waiter.await()
                // Noted first: what follows can end the account this was asked under, and the answer is then not given.
                if (ack.error == ACCOUNT_CHANGED) refused.set(true)
                if (envelope.accountSession == null && ack.error == ACCOUNT_CHANGED) accounts.phoneKnowsSessions()
                ack.takeIf { current() }
            }
        } finally {
            pending.remove(envelope.id, waiter)
            waiter.cancel()
        }
    }

    fun onAck(ack: CommandAck) {
        pending.remove(ack.id)?.complete(ack)
    }
}
