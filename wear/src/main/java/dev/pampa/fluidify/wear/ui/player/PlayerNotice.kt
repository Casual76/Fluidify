package dev.pampa.fluidify.wear.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.link.LinkStatus

/**
 * What is wrong, or being waited for, in one sentence: the watch's own playback first ([status]:
 * starting, needs Premium), then the phone. Null when there is nothing to say.
 *
 * One place, because it is said twice: short on room in the player's capsule, and in full at the
 * top of the song's options, which is where a press on that capsule leads.
 */
@Composable
internal fun playerNotice(status: String?, link: LinkStatus): String? =
    status ?: linkMessage(link)?.let { stringResource(it) }

/** Why the phone is not answering. Null when it is. */
internal fun linkMessage(link: LinkStatus): Int? = when (link) {
    LinkStatus.CONNECTED, LinkStatus.UNKNOWN -> null
    LinkStatus.UNREACHABLE -> R.string.phone_unreachable
    LinkStatus.NOT_FOUND -> R.string.phone_not_found
    LinkStatus.NO_ANSWER -> R.string.phone_no_answer
    LinkStatus.SIGNATURE_MISMATCH -> R.string.signature_mismatch
    LinkStatus.PHONE_OUTDATED -> R.string.phone_outdated
    LinkStatus.WATCH_OUTDATED -> R.string.watch_outdated
}

/** How long the song's title stays when it takes turns with a notice. */
internal const val TITLE_TURN_MS = 4_000L

/**
 * How long a notice stays when it takes turns with the title: enough to read it, and for one too
 * long for the line to run through to its end ([NoticeVelocityDp] a second).
 */
internal fun noticeTurnMs(notice: String): Long = 3_500L + notice.length * 90L
