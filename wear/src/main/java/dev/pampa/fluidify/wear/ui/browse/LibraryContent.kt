package dev.pampa.fluidify.wear.ui.browse

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Heart
import com.adamglin.phosphoricons.regular.Disc
import com.adamglin.phosphoricons.regular.MusicNote
import com.adamglin.phosphoricons.regular.Playlist
import com.adamglin.phosphoricons.regular.User
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.antigravity.fluidengine.wear.components.FluidWearListScope
import dev.pampa.fluidify.wear.ui.common.failedRow
import dev.antigravity.fluidengine.wear.components.loadingItem
import dev.antigravity.fluidengine.wear.components.noticeItem
import dev.pampa.fluidify.wear.ui.common.staleRow

/**
 * Loads something the phone has, showing the copy kept on the watch first.
 *
 * [peek] answers from memory in the first frame (or not at all); [cached] reads the copy on the
 * watch's disk, off the main thread; [fetch] goes over Bluetooth and replaces it when it returns.
 * A failed fetch keeps whatever was shown, and says so ([PhoneData.failed] with a value): see
 * [phoneDataNotices]. Nothing is read or fetched while [enabled] is false, which is how a screen
 * composed ahead of time (the Home, one swipe away) waits until it is looked at.
 */
@Composable
fun <T> rememberPhoneData(
    key: Any,
    cached: () -> T?,
    peek: () -> T? = { null },
    enabled: Boolean = true,
    fetch: suspend () -> Result<T>,
): PhoneData<T> {
    val sessions = dev.pampa.fluidify.wear.link.PhoneAccountSession.forContext(LocalContext.current)
    val phoneAccount by sessions.scope.collectAsState()
    var state by remember(key, phoneAccount) { mutableStateOf(PhoneData(peek(), loading = true, failed = false)) }
    val attempt = remember(key, phoneAccount) { mutableIntStateOf(0) }
    LaunchedEffect(key, phoneAccount, enabled, attempt.intValue) {
        val account = phoneAccount ?: return@LaunchedEffect
        if (!enabled) return@LaunchedEffect
        if (state.value == null) {
            withContext(Dispatchers.IO) { cached() }?.let { kept -> if (sessions.isCurrent(account) && state.value == null) state = state.copy(value = kept) }
        }
        state = state.copy(loading = true, failed = false)
        val result = fetch()
        if (!sessions.isCurrent(account)) return@LaunchedEffect
        state = state.copy(value = result.getOrNull() ?: state.value, loading = false, failed = result.isFailure)
    }
    val retry: () -> Unit = remember(key, phoneAccount) { { attempt.intValue++ } }
    // With no account there is nobody to ask for, and nothing on its way.
    if (phoneAccount == null) return PhoneData(value = null, loading = false, failed = false, signedOut = true)
    return state.copy(retry = retry)
}

/**
 * What the phone's answer is, as far as it is known: [value] is what there is to show (the fresh
 * copy, or the one kept on the watch), [loading] that a fetch is on its way, [failed] that the last
 * one did not come back, and [retry] asks again. [signedOut]: the phone has not said who is signed
 * in (never met, or signed out), so there is nothing to ask it.
 */
data class PhoneData<T>(
    val value: T?,
    val loading: Boolean,
    val failed: Boolean,
    val retry: () -> Unit = {},
    val signedOut: Boolean = false,
)

/** The words a list says about its data, read where strings can be (see [phoneDataNotices]). */
class PhoneDataTexts(val loading: String, val failed: String, val notUpdated: String, val retry: String, val signedOut: String)

@Composable
fun rememberPhoneDataTexts(): PhoneDataTexts = PhoneDataTexts(
    loading = stringResource(R.string.loading),
    failed = phoneFailedText(),
    notUpdated = stringResource(R.string.not_updated),
    retry = stringResource(R.string.retry),
    signedOut = if (phoneTooOld()) stringResource(R.string.phone_outdated) else stringResource(R.string.engine_needs_phone),
)

/** The phone's Fluidify is what is in the way; see PhoneAccountSession.outdated. */
@Composable
private fun phoneTooOld(): Boolean =
    dev.pampa.fluidify.wear.link.PhoneAccountSession.forContext(LocalContext.current).outdated.collectAsState().value

/** Why something asked of the phone did not come: an old phone is said to be one. */
@Composable
fun phoneFailedText(): String = stringResource(if (phoneTooOld()) R.string.phone_outdated else R.string.couldnt_load)

/**
 * Says what a list built from [data] has to say about it, and gives back what there is to show:
 *
 *  - nobody signed in: what to do about it, in place of a spinner that never ends;
 *  - nothing yet and still asking: a spinner;
 *  - nothing and the ask failed: why, and a Retry;
 *  - the copy kept on the watch, but the ask failed: a small "not updated" row over it, with Retry.
 *
 * Null when there is nothing to show, and the list has said why.
 */
fun <T : Any> FluidWearListScope.phoneDataNotices(data: PhoneData<T>, texts: PhoneDataTexts): T? {
    val value = data.value
    when {
        data.signedOut -> noticeItem(texts.signedOut)
        value == null && data.failed -> failedRow(texts.failed, texts.retry, data.retry)
        value == null -> loadingItem(texts.loading)
        data.failed -> staleRow(texts.notUpdated, texts.retry, data.retry)
    }
    return value
}

/**
 * What the phone said it cannot give, with its reason and a way to ask again: the reason (signed
 * out, offline) is often gone by the time it has been read.
 */
fun <T> FluidWearListScope.unavailableItem(reason: String, data: PhoneData<T>, texts: PhoneDataTexts) {
    if (data.loading) loadingItem(texts.loading) else failedRow(reason, texts.retry, data.retry)
}

/** Pulling a list down to ask again: [refresh] asks, [refreshing] while that question is out. */
class PullToRefresh(val refreshing: Boolean, val refresh: () -> Unit)

/**
 * The pull of a list built from [data]. The arc is lit only for a refresh somebody asked for: the
 * quiet one every screen does as it opens is not news.
 */
@Composable
fun <T> rememberPullToRefresh(data: PhoneData<T>, ask: () -> Unit = data.retry): PullToRefresh {
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(data.loading) { if (!data.loading) asked = false }
    return PullToRefresh(refreshing = asked && data.loading) {
        asked = true
        ask()
    }
}

/** What a Spotify uri is, for a page opened with nothing but one. */
fun kindOf(uri: String): LibraryKind = when {
    uri.startsWith("spotify:track:") -> LibraryKind.TRACK
    uri.startsWith("spotify:album:") -> LibraryKind.ALBUM
    uri.startsWith("spotify:artist:") -> LibraryKind.ARTIST
    uri.endsWith(":collection") -> LibraryKind.LIKED
    else -> LibraryKind.PLAYLIST
}

/** The tile icon for a row whose cover has not arrived. */
fun kindIcon(kind: LibraryKind): ImageVector = when (kind) {
    LibraryKind.ALBUM -> PhosphorIcons.Regular.Disc
    LibraryKind.ARTIST -> PhosphorIcons.Regular.User
    LibraryKind.TRACK -> PhosphorIcons.Regular.MusicNote
    LibraryKind.LIKED -> PhosphorIcons.Fill.Heart
    else -> PhosphorIcons.Regular.Playlist
}
