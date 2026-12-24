package dev.lelonio.square.wear

import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.pampa.fluidify.wear.protocol.Command
import dev.pampa.fluidify.wear.protocol.CommandEnvelope
import dev.pampa.fluidify.wear.protocol.RpcMethod
import dev.pampa.fluidify.wear.protocol.RpcRequest

/**
 * Older remotes can still operate transport, like Android media buttons do.
 *
 * The rest is for a watch known to be from before the session (2.0.1), while it waits for its update:
 * `answersWithoutSession` says that this one is, and that the account is the one it was last told of
 * (see [PhoneWearBridge.answersWithoutSession]). Any other request without a session has no account.
 */
internal object WearCommandAccess {
    fun capture(accounts: AccountLocalDataCoordinator, envelope: CommandEnvelope,
        answersWithoutSession: (AccountLocalDataCoordinator.Access) -> Boolean = { false }): AccountLocalDataCoordinator.Access? {
        // An explicit stale session must never be rebound to a different account.
        if (envelope.accountSession != null) return accounts.captureRequest(envelope.accountSession)
        return when (val command = envelope.command) {
            Command.Play, Command.Pause, Command.TogglePlay, Command.Next, Command.Previous,
            is Command.SeekTo, is Command.SetShuffle, is Command.SetRepeat,
            is Command.SleepTimer -> accounts.capture()
            is Command.SetVolume -> if (command.deviceId == null ||
                command.deviceId == PhoneWearBridge.PHONE_DEVICE_ID) accounts.capture()
                else accounts.capture()?.takeIf(answersWithoutSession)
            // Library writes, track/context selection and transfers retain account correlation.
            else -> accounts.capture()?.takeIf(answersWithoutSession)
        }
    }

    fun capture(accounts: AccountLocalDataCoordinator, request: RpcRequest,
        answersWithoutSession: (AccountLocalDataCoordinator.Access) -> Boolean): AccountLocalDataCoordinator.Access? {
        if (request.accountSession != null) return accounts.captureRequest(request.accountSession)
        // The downloads' sidecars carry their keys: only to a watch that says whose they are for.
        if (request.method is RpcMethod.Downloads) return null
        return accounts.capture()?.takeIf(answersWithoutSession)
    }
}
