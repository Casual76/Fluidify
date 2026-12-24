package dev.pampa.fluidify.wear.link

import android.content.Context
import android.content.SharedPreferences
import dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority
import dev.pampa.fluidify.wear.protocol.ACCOUNT_SESSION_SINCE
import dev.pampa.fluidify.wear.protocol.AccountState
import dev.pampa.fluidify.wear.protocol.AckErrors
import dev.pampa.fluidify.wear.protocol.predatesAccountSession
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Phone-issued correlation only. It cannot authenticate Spotify or choose a phone account.
 *
 * A phone from before the session (2.0.1) sends none. It is still spoken to, as a watch of its own
 * age did, but only while the last thing it said of itself is a version that never had one
 * ([phoneSays]): a phone that knows sessions and has not sent its own yet has no scope at all.
 */
class PhoneAccountSession internal constructor(
    private val prefs: SharedPreferences,
    /** Who the watch itself is signed in as: what an old phone means when it says "signed in" and no name. */
    private val ownAccount: () -> String? = { null },
) {
    /** [session] is null only for a phone from before sessions; see [PhoneAccountSession]. */
    data class Scope(val namespace: String, val session: String?) {
        /** False when an old phone never said whose account it has, and the watch has none of its own. */
        val known: Boolean get() = namespace != UNKNOWN_ACCOUNT
    }
    private val gate = Any()
    private val mutable = MutableStateFlow(read())
    val scope = mutable.asStateFlow()
    private val mutableOutdated = MutableStateFlow(mutable.value == null && oldPhone())
    /** The phone is too old, and there is no account to speak to it for: what is asked of it cannot be done. */
    val outdated = mutableOutdated.asStateFlow()
    /** No phone has said who is signed in since this version of the watch app is here. */
    val neverTold: Boolean get() = !prefs.getBoolean("told", false)
    /**
     * There is no account to speak for, and a hello may bring one: nobody has said who is signed in; or
     * an old phone had signed out, and says that it is in again only to a watch that greets it; or it
     * is signed in, and how old it is, or its session, has still to come.
     */
    val unheard: Boolean get() = synchronized(gate) {
        mutable.value == null && (neverTold || oldPhone() || prefs.getBoolean("sessionless", false))
    }
    /** The phone has said that nobody is signed in on it. */
    val signedOut: Boolean get() = synchronized(gate) {
        mutable.value == null && !neverTold && !prefs.getBoolean("sessionless", false)
    }
    /** False when the phone's last word was "signed in" with no name: whose account it is, is a guess. */
    val nameSaid: Boolean get() = prefs.getBoolean("name-said", true)

    /** Why there is no account to speak for, when the phone has said it; null when it has not been heard. */
    fun absence(): String? = when {
        outdated.value -> AckErrors.PHONE_OUTDATED
        signedOut -> AckErrors.PHONE_SIGNED_OUT
        else -> null
    }

    fun capture(): Scope? = synchronized(gate) {
        // The watch may have signed in since: then the nameless account has a name.
        if (mutable.value?.known == false) refresh()
        mutable.value
    }
    fun isCurrent(value: Scope): Boolean = synchronized(gate) { mutable.value == value }
    fun <T> use(value: Scope, block: () -> T): T = synchronized(gate) {
        if (mutable.value != value) throw kotlinx.coroutines.CancellationException("Phone account changed")
        block()
    }
    fun useIfCurrent(value: Scope?, block: () -> Unit): Boolean = synchronized(gate) {
        if (mutable.value != value) return@synchronized false
        block()
        true
    }
    fun accept(account: AccountState) = synchronized(gate) {
        val previousAt = prefs.getLong("changed-at", 0)
        if (account.changedAtEpochMs > 0 && account.changedAtEpochMs < previousAt) return@synchronized false
        // After a sign-out, the item it overtook is not news, even read again from the Data Layer.
        if (prefs.getBoolean("cleared", false) && account.changedAtEpochMs in 1..previousAt) return@synchronized false
        val namespace = account.localDataNamespace
        val session = account.localDataSession
        val next = if (account.signedIn && !namespace.isNullOrBlank() &&
            !session.isNullOrBlank()) Scope(namespace, session) else null
        val sessionless = account.signedIn && namespace.isNullOrBlank() && session.isNullOrBlank()
        // An old phone woken with its engine down says "signed in" without the name it said before.
        val name = if (!sessionless) null else account.username
            ?: prefs.getString("username", null).takeIf { prefs.getBoolean("sessionless", false) }
        check(prefs.edit().putString("namespace", next?.namespace).putString("session", next?.session)
            .putBoolean("sessionless", sessionless).putString("username", name)
            .putBoolean("name-said", !sessionless || account.username != null)
            .putBoolean("told", true).remove("cleared")
            .putLong("changed-at", maxOf(previousAt, account.changedAtEpochMs)).commit())
        refresh()
        true
    }
    /** The phone's own [versionCode], from its hello: the only thing that can make it an old one. */
    fun phoneSays(versionCode: Long) = synchronized(gate) {
        if (versionCode <= 0) return@synchronized
        if (prefs.getLong("phone-version", 0) != versionCode) check(prefs.edit().putLong("phone-version", versionCode).commit())
        refresh()
    }
    /** It refused a request for want of a session, which an old phone cannot do: it has been updated. */
    fun phoneKnowsSessions() = synchronized(gate) { if (oldPhone()) phoneSays(ACCOUNT_SESSION_SINCE) }
    fun clear() = synchronized(gate) {
        check(prefs.edit().remove("namespace").remove("session").remove("sessionless").remove("username")
            .putBoolean("told", true).putBoolean("cleared", true).commit())
        refresh()
    }
    private fun oldPhone() = predatesAccountSession(prefs.getLong("phone-version", 0))
    private fun refresh() {
        mutable.value = read()
        mutableOutdated.value = mutable.value == null && oldPhone()
    }
    private fun read(): Scope? {
        val namespace = prefs.getString("namespace", null)
        val session = prefs.getString("session", null)
        if (namespace != null && session != null) return Scope(namespace, session)
        if (!prefs.getBoolean("sessionless", false) || !oldPhone()) return null
        val name = prefs.getString("username", null) ?: ownAccount()
        // The same name for the same account as a newer phone gives: its pages and lists stay its own.
        return Scope(name?.let(WatchDownloadAuthority::namespace) ?: UNKNOWN_ACCOUNT, null)
    }
    companion object {
        private const val UNKNOWN_ACCOUNT = "unknown"
        private val instances = mutableMapOf<String, PhoneAccountSession>()
        fun forContext(context: Context): PhoneAccountSession = synchronized(instances) {
            val app = context.applicationContext
            instances.getOrPut(app.filesDir.absolutePath) {
                PhoneAccountSession(app.getSharedPreferences("phone-account-session", Context.MODE_PRIVATE)) {
                    WatchDownloadAuthority.readCredential(File(app.filesDir, "librespot/reusable/credentials.json"))?.first
                        ?: app.getSharedPreferences("standalone", Context.MODE_PRIVATE).getString("username", null)
                }
            }
        }
    }
}
