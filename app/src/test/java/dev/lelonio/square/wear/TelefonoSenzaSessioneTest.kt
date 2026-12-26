package dev.lelonio.square.wear

import android.app.Application
import android.content.Context
import android.os.Looper
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.pampa.fluidify.wear.protocol.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** The real bridge of the phone, with the Data Layer replaced by two lists. A new one is a new process. */
internal class TelefonoVero(context: Context, val account: AccountLocalDataFixture = AccountLocalDataFixture(),
    /** False: the Data Layer takes nothing, and the watch is told of nobody. */
    @Volatile var reaches: Boolean = true) {
    /** Path and bytes, in the order they left. */
    val sent = mutableListOf<Pair<String, ByteArray>>()
    val put = mutableListOf<String>()
    /** What a watch has left in the Data Layer, by path; null: it cannot be read. */
    @Volatile var fromTheWatch: Map<String, ByteArray>? = null
    /** What was left in the Data Layer, by path: the last of each. */
    val items = mutableMapOf<String, ByteArray>()
    /** What the watch does as a message reaches it. */
    @Volatile var arrives: (String, ByteArray) -> Unit = { _, _ -> }
    val app: SquareApplication
    val bridge: PhoneWearBridge
    init {
        // No manifest is asked for, and no setting is waiting to go.
        context.getSharedPreferences("square_watch", 0).edit().putBoolean("auto_update", false).putBoolean("settings_pending", false).commit()
        app = SquareApplication()
        ReflectionHelpers.callInstanceMethod<Unit>(app, "attachBaseContext", ReflectionHelpers.ClassParameter.from(Context::class.java, context))
        ReflectionHelpers.setField(app, "accountLocalData\$delegate", lazyOf(account.accounts))
        val link = WearLink(app, connectedNodes = { emptyList() }, readItem = { checkNotNull(fromTheWatch)[it] },
            sendMessage = { _, path, bytes -> synchronized(sent) { sent += path to bytes }; arrives(path, bytes) },
            putItem = { check(reaches); synchronized(put) { put += it.uri.path.orEmpty(); it.data?.let { bytes -> items[it.uri.path.orEmpty()] = bytes } } })
        link.noteWatchSeen()
        bridge = PhoneWearBridge(app, link)
    }
    suspend fun command(node: String, envelope: CommandEnvelope): CommandAck {
        synchronized(sent) { sent.clear() }
        bridge.onCommand(node, envelope)
        return WearCodec.decode(CommandAck.serializer(), sent.last { it.first == WearPaths.ACK }.second)
    }
    /** From a thread of its own, as Play Services does: the queue is read on the main one. */
    fun question(node: String, request: RpcRequest): RpcResponse {
        synchronized(sent) { sent.clear() }
        aside { bridge.rpc.onRequest(node, request) }
        return WearCodec.decode(RpcResponse.serializer(), sent.last { it.first == WearPaths.RPC_REPLY }.second)
    }
}

/** [work] on a thread that is not the main one, which is [busy] for a moment and then does its part. */
private fun <T> aside(busy: Long = 0, work: suspend () -> T): T {
    val asked = CoroutineScope(Dispatchers.IO).async { work() }
    Thread.sleep(busy)
    val limit = System.nanoTime() + 5_000_000_000L
    while (!asked.isCompleted) {
        check(System.nanoTime() < limit) { "the watch is not answered" }
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(5)
    }
    return runBlocking { asked.await() }
}

/**
 * Who the phone answers without a session: an old watch, for the account it was told of, and nobody else.
 * Asked of the real bridge, from the message that comes in to the one that goes out.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = WatchSelectionTest.Host::class)
class TelefonoSenzaSessioneTest {
    private val context get() = RuntimeEnvironment.getApplication() as Application
    private val pin = CommandEnvelope(1, Command.SetPinned("spotify:playlist:x", true))
    private val queue = RpcRequest(2, RpcMethod.Queue())
    @Before fun clean() { context.getSharedPreferences("square_watch", 0).edit().clear().commit() }

    @Test fun onlyAnOldWatchAndOnlyForTheAccountItWasToldOf() = runBlocking {
        val phone = TelefonoVero(context)
        phone.account.connect("alba")
        phone.bridge.auth.publishAccount()
        fun answers(node: String) = WearCommandAccess.capture(phone.account.accounts, pin, phone.bridge.answersWithoutSession(node)) != null
        assertFalse("never heard", answers("orologio"))
        phone.bridge.updates.onWatchHello("orologio", Hello(Role.WATCH, "3.0.0", 40))
        assertFalse("a watch that knows sessions", answers("orologio"))
        phone.bridge.updates.onWatchHello("orologio", Hello(Role.WATCH, "2.0.1", 24))
        assertTrue(answers("orologio")); assertFalse("another watch", answers("altro"))
        phone.reaches = false
        phone.account.connect("bruno")
        assertFalse("not told of this account yet", answers("orologio"))
        phone.reaches = true
        phone.bridge.auth.publishAccount()
        assertTrue(answers("orologio"))
    }

    @Test fun theMessagesThemselvesAreAnsweredByThatRule() = runBlocking {
        val phone = TelefonoVero(context)
        val session = phone.account.connect("alba").requestSession
        phone.bridge.auth.publishAccount()
        for (hello in listOf(null, Hello(Role.WATCH, "3.0.0", 40))) {
            hello?.let { phone.bridge.updates.onWatchHello("orologio", it) }
            assertEquals("account-changed", phone.command("orologio", pin).error)
            assertEquals("account-changed", phone.question("orologio", queue).error)
            assertTrue("with its session, it is", phone.question("orologio", queue.copy(accountSession = session)).ok)
        }
        phone.bridge.updates.onWatchHello("orologio", Hello(Role.WATCH, "2.0.1", 24))
        assertNull(phone.command("orologio", pin).error)
        assertTrue(phone.question("orologio", queue).ok)
        assertEquals("account-changed", phone.command("altro", pin).error)
        assertEquals("account-changed", phone.question("altro", queue).error)
        assertEquals("no keys", "account-changed", phone.question("orologio", RpcRequest(3, RpcMethod.Downloads(listOf("spotify:track:x")))).error)
    }

    /** The app closed on the phone, and a playlist touched on the tile of a 2.0.1 watch: this process is born of it. */
    @Test fun theFirstTouchFindsAPhoneThatWasAsleep() = runBlocking {
        TelefonoVero(context).bridge.updates.onWatchHello("orologio", Hello(Role.WATCH, "2.0.1", 24))
        for (question in listOf(false, true)) {
            val account = AccountLocalDataFixture().apply { connect("alba") }
            // Play Services brings the message on its own thread, and what the bridge does as it is
            // made waits for the main one: the message comes first.
            val phone = aside(busy = 300) {
                TelefonoVero(context, account).also {
                    if (question) it.bridge.rpc.onRequest("orologio", queue) else it.bridge.onCommand("orologio", pin)
                }
            }
            if (question) assertTrue(WearCodec.decode(RpcResponse.serializer(), phone.sent.last { it.first == WearPaths.RPC_REPLY }.second).ok)
            else assertNull(WearCodec.decode(CommandAck.serializer(), phone.sent.last { it.first == WearPaths.ACK }.second).error)
            assertTrue("told whose it is", WearPaths.ACCOUNT in phone.put)
        }
        // Nobody signed in: told so, and nothing done.
        val empty = TelefonoVero(context)
        assertEquals("account-changed", empty.command("orologio", pin).error)
    }
}
