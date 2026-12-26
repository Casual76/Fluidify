package dev.lelonio.square.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.fluidNotificationFocusedField
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.lelonio.square.R
import dev.lelonio.square.data.FriendListen
import dev.lelonio.square.ui.theme.Ink
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

/**
 * Who the account follows, and what they were last heard playing.
 *
 * Spotify's own friend activity, which the desktop client keeps down its side
 * and the phone app does not have at all. A panel rather than a page: it is
 * something to glance at on the way to something else, and a tab of its own
 * would make a whole destination out of a list that is often three lines long.
 *
 * Every row is a way in. Somebody's song is a song, so tapping one offers it
 * exactly as a link to it would.
 */
@Composable
fun FriendsPanel(
    visible: Boolean,
    friends: List<FriendListen>,
    onOpenTrack: (FriendListen) -> Unit,
    onDismiss: () -> Unit,
    /**
     * Follows somebody by their profile link or username.
     *
     * Typed rather than searched because Spotify has no user search: see
     * MainViewModel.addFriend.
     */
    onAddFriend: (String) -> Unit = {},
    addState: dev.lelonio.square.ui.MainViewModel.AddFriend =
        dev.lelonio.square.ui.MainViewModel.AddFriend.IDLE,
) {
    // The engine's pop-up (3.0): the modal host draws the scrim, the panel is
    // the glass every floating pane in the family is made of, and back closes
    // it. The app's own panel stood over a 28 dp blur of the page in its own
    // glass, and with no BackHandler a back used to pop the page underneath.
    dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal(
        visible = visible,
        onDismissRequest = onDismiss,
        paneTitle = stringResource(R.string.friends_listening),
    ) {
        BoxWithConstraints {
            // Where the panel is lower than its list and its field — on a phone on its side, at 200%
            // text, or with the keyboard up — all of it scrolls: otherwise the button is cut in half
            // and engine 4.0.1's single-line clearable field throws if left with less than 40 dp.
            val whole = lowWindow || friends.isEmpty() ||
                maxHeight < 280.dp || maxHeight / LocalDensity.current.fontScale < 280.dp
            val columnScroll = rememberScrollState()
            val fieldScroll = rememberScrollState()
            Column((if (whole) Modifier.verticalScroll(columnScroll) else Modifier).padding(vertical = 22.dp)) {
                Text(
                    stringResource(R.string.friends_listening),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                    modifier = Modifier.padding(horizontal = PageMargin),
                )

                if (friends.isEmpty()) {
                    // Says why it is empty, because there are three reasons and
                    // none of them is a failure the listener could act on.
                    FluidInlineMessage(
                        message = stringResource(R.string.friends_none),
                        tone = FluidTone.Neutral,
                        modifier = Modifier.padding(horizontal = PageMargin, vertical = 12.dp),
                    )
                } else if (whole) friends.forEach { friend ->
                    FriendRow(friend) { onOpenTrack(friend) }
                } else LazyColumn(
                    Modifier
                        .padding(top = 6.dp)
                        // What the field under it leaves, which is measured first: with the keyboard up the panel is
                        // short, and it was the field being typed in that had no room (G1-12).
                        .weight(1f, fill = false)
                        // Bounded, so a well-connected account gets a list that
                        // scrolls rather than a panel taller than the screen.
                        .heightIn(max = 420.dp),
                ) {
                    items(friends, key = { it.userUri + it.trackUri }) { friend ->
                        FriendRow(friend) { onOpenTrack(friend) }
                    }
                }

                // When the outer column does not scroll, give the field its own scroll container so a
                // tight bounded height can never leave FluidTextField below its 40 dp minimum. One
                // call site keeps typed text and focus when `whole` flips as the keyboard rises.
                Box(if (whole) Modifier else Modifier.verticalScroll(fieldScroll)) {
                    AddFriendField(addState, onAddFriend)
                }
            }
        }
    }
}

/**
 * Where a friend is added, at the foot of the list of them.
 *
 * A field rather than a search box, and the difference matters: nothing is
 * being looked up. Spotify's search has never covered people, so the only way
 * to reach somebody is the profile they sent you — as a link, as a
 * `spotify:user:` uri, or as their name on its own. All three are accepted.
 */
@Composable
internal fun AddFriendField(
    state: dev.lelonio.square.ui.MainViewModel.AddFriend,
    onAdd: (String) -> Unit,
) {
    var typed by remember { mutableStateOf("") }
    // Added: the name has done its work, and stood in the way of the next one (G1-41).
    LaunchedEffect(state) {
        if (state == dev.lelonio.square.ui.MainViewModel.AddFriend.DONE) typed = ""
    }
    val working = state == dev.lelonio.square.ui.MainViewModel.AddFriend.WORKING

    Column(
        Modifier.padding(start = PageMargin, end = PageMargin, top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Over its button and as wide as the panel: beside it there was room for half of what it asks for, and with
        // large letters for two dots of it (B-04).
        FluidTextField(
            value = typed,
            onValueChange = { typed = it },
            placeholder = stringResource(R.string.add_friend_hint),
            singleLine = true,
            enabled = !working,
            glass = false,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (!working) onAdd(typed) }),
            modifier = Modifier
                .fillMaxWidth()
                .fluidNotificationFocusedField(),
        )
        FluidButton(
            text = stringResource(R.string.add_friend),
            onClick = { onAdd(typed) },
            style = FluidButtonStyle.Tinted,
            size = FluidButtonSize.Medium,
            // `loading` alone (ricontrollo dei componenti, minore): it already stops a second tap, and with
            // `enabled = false` too the button was veiled at 40% under its own spinner.
            loading = working,
        )

        val status = when (state) {
            dev.lelonio.square.ui.MainViewModel.AddFriend.DONE ->
                R.string.add_friend_done to FluidTone.Success
            dev.lelonio.square.ui.MainViewModel.AddFriend.FAILED ->
                R.string.add_friend_failed to FluidTone.Danger
            dev.lelonio.square.ui.MainViewModel.AddFriend.ERROR ->
                R.string.add_friend_error to FluidTone.Danger
            else -> null
        }
        if (status != null) {
            FluidInlineMessage(
                message = stringResource(status.first),
                tone = status.second,
            )
        }
    }
}

@Composable
private fun FriendRow(friend: FriendListen, onClick: () -> Unit) {
    // Where they were playing it from, and how long ago. Both are what
    // makes this activity rather than a list of names.
    val detail = listOfNotNull(
        friend.contextName.takeIf { it.isNotEmpty() },
        ago(friend.at),
    ).joinToString(" · ")
    FluidListRow(
        title = friend.userName,
        subtitle = "${friend.trackName} · ${friend.artist}",
        meta = detail.takeIf { it.isNotEmpty() },
        titleMaxLines = 1,
        subtitleMaxLines = 1,
        leading = {
            Box {
                Artwork(
                    url = friend.avatarUrl,
                    title = friend.userName,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape),
                    corner = 22.dp,
                    decodeSize = 44.dp,
                )
                // The cover, tucked into the corner of the person. Two pictures of
                // equal size would be a row about two things; this one is about a
                // person, and what they are playing is the caption.
                Artwork(
                    url = friend.artworkUrl,
                    title = friend.trackName,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(start = 20.dp, top = 20.dp)
                        .size(22.dp),
                    corner = 6.dp,
                    decodeSize = 22.dp,
                )
            }
        },
        leadingTile = false,
        disclosure = false,
        onClick = onClick,
        // The engine's row starts at 16, and the title over it at the margin of the page.
        modifier = Modifier.padding(horizontal = PageMargin - 16.dp),
    )
}

/**
 * How long ago, in the coarsest unit that still says something.
 *
 * Minutes for the last hour, then hours, then days. A timestamp to the second
 * would be both more precise and less useful: nobody reads this to know when,
 * only whether it was now.
 */
@Composable
private fun ago(at: Long): String? {
    val minutes = (System.currentTimeMillis() - at) / 60_000
    return when {
        minutes < 0 -> null
        minutes < 1 -> stringResource(R.string.just_now)
        minutes < 60 -> stringResource(R.string.minutes_ago, minutes)
        minutes < 60 * 24 -> stringResource(R.string.hours_ago, minutes / 60)
        else -> stringResource(R.string.days_ago, minutes / (60 * 24))
    }
}
