package dev.pampa.fluidify.wear.update

import android.content.Context
import android.content.SharedPreferences
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.link.PhoneLink
import dev.pampa.fluidify.wear.protocol.Hello
import dev.pampa.fluidify.wear.protocol.PhoneSettings
import dev.pampa.fluidify.wear.protocol.UpdateChannels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * What the phone decided for the two of them: whether updates install by themselves, and the
 * release line ([UpdateChannelPrefs]). One choice, made on the phone: "off" there used to leave the
 * watch's own weekly check on.
 *
 * It arrives two ways, in a hello and in a DataItem (see [PhoneSettings]), which can cross: the
 * choice made later wins. A phone of before the field says nothing, and the watch's own switch then
 * decides, as it always did; so it does when there is no phone any more and somebody turns the
 * switch here ([takeOver]). Until they do, the phone's last word stands.
 */
internal object AutoUpdatePrefs {
    /** The key, in the same preferences as the channel. */
    const val KEY = "auto_update_phone"
    private const val KEY_NODE = "settings_node"
    private const val KEY_SET_AT = "settings_set_at"
    private const val KEY_SENT_AT = "settings_sent_at"

    /** When the phone last said anything at all; unlike the last hello, kept by its music too. */
    const val KEY_HEARD = "phone_heard_at"

    /** Not heard for this long, the phone is no longer who decides. */
    const val GONE_MS = 7 * 24 * 60 * 60_000L

    private val _revision = MutableStateFlow(0)

    /** Moves when any of this changes, for a screen that shows it. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private fun prefs(context: Context) = context.getSharedPreferences(PhoneLink.PREFS, Context.MODE_PRIVATE)

    fun fromPhone(context: Context): Boolean? =
        prefs(context).let { if (it.contains(KEY)) it.getBoolean(KEY, true) else null }

    /** A hello is live: it comes from the phone that is there. Only a newer choice of the same phone outlasts it. */
    fun onHello(context: Context, node: String, hello: Hello) {
        val prefs = prefs(context)
        val choice = hello.autoUpdate
        if (choice == null) {
            write(prefs.edit().remove(KEY).remove(KEY_NODE).remove(KEY_SET_AT).remove(KEY_SENT_AT)
                .putString(UpdateChannelPrefs.KEY, UpdateChannels.parse(hello.updateChannel)))
            return
        }
        val crossed = prefs.getString(KEY_NODE, null) == node && hello.settingsSetAtEpochMs in 1 until prefs.getLong(KEY_SET_AT, 0)
        if (!crossed) write(prefs.edit(), node, choice, hello.updateChannel, hello.settingsSetAtEpochMs, hello.sentAtEpochMs)
    }

    /** A DataItem can be old news: it counts when its choice is newer than the one held. */
    fun onSettings(context: Context, node: String, settings: PhoneSettings) {
        val prefs = prefs(context)
        val held = prefs.getString(KEY_NODE, null)
        val newer = when (held) {
            null -> true
            node -> settings.setAtEpochMs > prefs.getLong(KEY_SET_AT, 0)
            else -> settings.sentAtEpochMs > prefs.getLong(KEY_SENT_AT, 0)
        }
        if (newer) write(prefs.edit(), node, settings.autoUpdate, settings.updateChannel, settings.setAtEpochMs, settings.sentAtEpochMs)
    }

    private fun write(edit: SharedPreferences.Editor, node: String, choice: Boolean, channel: String, setAt: Long, sentAt: Long) = write(
        edit.putBoolean(KEY, choice).putString(UpdateChannelPrefs.KEY, UpdateChannels.parse(channel))
            .putString(KEY_NODE, node).putLong(KEY_SET_AT, setAt).putLong(KEY_SENT_AT, sentAt),
    )

    private fun write(edit: SharedPreferences.Editor) {
        edit.apply()
        _revision.update { it + 1 }
    }

    /** The switch turned here: the choice is the watch's until a phone makes one again. */
    fun takeOver(context: Context) {
        val prefs = prefs(context)
        if (prefs.contains(KEY)) write(prefs.edit().remove(KEY))
    }

    /** The phone said something. Written at most once an hour: its music says something every few seconds. */
    fun onHeard(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val prefs = prefs(context)
        if (nowMs - prefs.getLong(KEY_HEARD, 0) !in 0 until HEARD_STEP_MS) prefs.edit().putLong(KEY_HEARD, nowMs).apply()
    }

    /** No phone with Fluidify is to be found, or none has been heard for a week. */
    fun phoneIsGone(context: Context, status: LinkStatus, nowMs: Long = System.currentTimeMillis()): Boolean =
        status == LinkStatus.NOT_FOUND || (status != LinkStatus.CONNECTED && nowMs - lastHeard(context, never = nowMs) > GONE_MS)

    /** Whether a phone has been heard in the last week, by a hello or by its music alone; never heard, no. */
    fun phoneHeardLately(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs - lastHeard(context, never = 0) < GONE_MS

    /** A watch updated from before [KEY_HEARD] has the last hello to go by. */
    private fun lastHeard(context: Context, never: Long): Long =
        prefs(context).let { it.getLong(KEY_HEARD, it.getLong(KEY_LAST_HELLO, never)) }

    /** Written by the versions before [KEY_HEARD], and only read since. */
    const val KEY_LAST_HELLO = "phone_seen_at"

    private const val HEARD_STEP_MS = 60 * 60_000L
}
