package dev.pampa.fluidify.wear.link

import com.google.android.gms.wearable.Node
import dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority
import dev.pampa.fluidify.wear.protocol.*
import java.util.UUID
import vecchia.beta7.AccountState as AccountB7
import vecchia.beta7.CommandAck as AckB7
import vecchia.beta7.CommandEnvelope as EnvelopeB7
import vecchia.beta7.Hello as HelloB7
import vecchia.beta7.Role as RoleB7
import vecchia.beta7.RpcRequest as RequestB7
import vecchia.beta7.RpcResponse as ResponseB7
import vecchia.beta7.WearCodec as CodecB7
import vecchia.v201.AccountState as Account201
import vecchia.v201.CommandAck as Ack201
import vecchia.v201.CommandEnvelope as Envelope201
import vecchia.v201.Hello as Hello201
import vecchia.v201.Role as Role201
import vecchia.v201.RpcRequest as Request201
import vecchia.v201.RpcResponse as Response201
import vecchia.v201.WearCodec as Codec201

internal enum class PhoneVersion(val code: Long, val hasSessions: Boolean) {
    V201(24, false), BETA7(31, true), V3(40, true),
}

/**
 * A phone at the other end of the messages: every byte it reads and writes goes through the real
 * protocol of its own version (tests/versioni-vecchie), and its rules are that version's. What it
 * says is written as the watch gets it: [account] is the item in the Data Layer, [deliver] its arrival.
 */
internal class FakePhone(var version: PhoneVersion, var account: String?) : Node {
    lateinit var link: PhoneLink
    var near = true
    /** False: the engine is down, and a 2.0.1 says "signed in" without a name. */
    var named = true
    /** What it says reaches the watch in a moment, and not when a test calls [deliver]. */
    var prompt = false
    /** Its hellos get lost. */
    var mute = false
    /** Its answers carry a session that is not its own any more. */
    var answersForAnother = false
    /** What was done, and for whom. */
    val applied = mutableListOf<Pair<String?, String>>()
    var refused = 0
    private var session = UUID.randomUUID().toString()
    private var lastSaid: Pair<Boolean, String?>? = null
    /** The account item as the Data Layer holds it. */
    var item: ByteArray? = null; private set
    private var undelivered: ByteArray? = null
    var at = 1_000L

    override fun getId() = "phone"
    override fun getDisplayName() = "Telefono"
    override fun isNearby() = near

    fun signIn(name: String?) { account = name; session = UUID.randomUUID().toString(); publish() }
    /** Installed over the old one: a new process, and nothing said yet. */
    fun update(to: PhoneVersion) { version = to; session = UUID.randomUUID().toString(); lastSaid = null }

    fun publish(force: Boolean = false) {
        val said = (account != null) to account.takeIf { named }
        when (version) {
            // Once for each change, as WearAuthGranter 2.0.1: a watch that was updated since does not hear it again.
            PhoneVersion.V201 -> {
                if (said == lastSaid) return
                item = Codec201.encode(Account201.serializer(), Account201(said.first, said.second, ++at))
            }
            PhoneVersion.BETA7 -> item = CodecB7.encode(AccountB7.serializer(),
                AccountB7(account != null, account, ++at, session.takeIf { account != null }, account?.let(WatchDownloadAuthority::namespace)))
            PhoneVersion.V3 -> { if (!force && said == lastSaid) return; item = WearCodec.encode(AccountState.serializer(),
                AccountState(account != null, account, ++at, session.takeIf { account != null }, account?.let(WatchDownloadAuthority::namespace))) }
        }
        lastSaid = said
        undelivered = item
    }

    /** The Data Layer brings what it has not brought yet. */
    fun deliver() {
        val bytes = undelivered ?: return
        if (!near) return
        undelivered = null
        link.onAccount(WearCodec.decode(AccountState.serializer(), bytes))
    }

    fun hello(wantsReply: Boolean = false) {
        val bytes = when (version) {
            PhoneVersion.V201 -> Codec201.encode(Hello201.serializer(), Hello201(Role201.PHONE, "2.0.1", version.code, wantsReply = wantsReply))
            PhoneVersion.BETA7 -> CodecB7.encode(HelloB7.serializer(), HelloB7(RoleB7.PHONE, "2.1.0-beta.7", version.code, wantsReply = wantsReply))
            PhoneVersion.V3 -> WearCodec.encode(Hello.serializer(), Hello(Role.PHONE, "3.0.0", version.code, wantsReply = wantsReply))
        }
        link.onHello(WearCodec.decode(Hello.serializer(), bytes), id)
    }

    fun receive(path: String, bytes: ByteArray) {
        check(near)
        when (path) {
            WearPaths.HELLO -> {
                if (mute) return
                val asks = if (version == PhoneVersion.V201) Codec201.decode(Hello201.serializer(), bytes).wantsReply
                    else CodecB7.decode(HelloB7.serializer(), bytes).wantsReply
                if (asks) hello()
                publish(force = true)
                if (prompt) deliver()
            }
            WearPaths.COMMAND -> command(bytes)
            WearPaths.RPC -> rpc(bytes)
        }
    }

    private fun command(bytes: ByteArray) {
        if (version == PhoneVersion.V201) {
            val asked = Codec201.decode(Envelope201.serializer(), bytes)
            applied += account to asked.command::class.simpleName!!
            ack(Codec201.encode(Ack201.serializer(), Ack201(asked.id, ok = true)))
            return
        }
        val asked = CodecB7.decode(EnvelopeB7.serializer(), bytes)
        val name = asked.command::class.simpleName!!
        // WearCommandAccess, both versions: transport for whoever is there, the rest for the session.
        val transport = name in setOf("Play", "Pause", "Next", "Previous", "TogglePlay")
        val admitted = account != null && (asked.accountSession == session || (asked.accountSession == null && transport))
        if (admitted) applied += account to name else { refused++; publish(force = true) }
        ack(CodecB7.encode(AckB7.serializer(), AckB7(asked.id, admitted, error = "account-changed".takeIf { !admitted })))
    }
    private fun ack(bytes: ByteArray) = link.onAck(WearCodec.decode(CommandAck.serializer(), bytes))

    private fun rpc(bytes: ByteArray) {
        val reply = if (version == PhoneVersion.V201) {
            val asked = Codec201.decode(Request201.serializer(), bytes)
            Codec201.encode(Response201.serializer(), Response201(asked.id, ok = true, payload = Codec201.json.encodeToJsonElement(
                vecchia.v201.LibraryPage.serializer(), vecchia.v201.LibraryPage(listOf(vecchia.v201.LibraryShelf(account.orEmpty(), emptyList()))))))
        } else {
            val asked = CodecB7.decode(RequestB7.serializer(), bytes)
            if (account == null || asked.accountSession != session) {
                refused++
                publish(force = true)
                CodecB7.encode(ResponseB7.serializer(), ResponseB7(asked.id, ok = false, error = "account-changed", accountSession = asked.accountSession))
            } else CodecB7.encode(ResponseB7.serializer(), ResponseB7(asked.id, ok = true, accountSession = if (answersForAnother) "di prima" else session, payload = CodecB7.json.encodeToJsonElement(
                vecchia.beta7.LibraryPage.serializer(), vecchia.beta7.LibraryPage(listOf(vecchia.beta7.LibraryShelf(account.orEmpty(), emptyList()))))))
        }
        link.onRpcReply(WearCodec.decode(RpcResponse.serializer(), reply))
    }
}
