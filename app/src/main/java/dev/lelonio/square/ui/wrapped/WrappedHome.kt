package dev.lelonio.square.ui.wrapped

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Sparkle
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackground
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackgroundCanvas
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.rememberCurrentDate
import dev.lelonio.square.R
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.data.wrapped.SpotifyWrapped
import dev.lelonio.square.data.wrapped.WrappedStatus
import dev.lelonio.square.data.wrapped.WrappedSeason
import kotlinx.coroutines.delay

/**
 * The account's Wrapped, when there is one to show today: in season, read for the account the
 * session holds now, and holding at least one story. Null otherwise, which hides the chip and
 * everything under it.
 *
 * Asks Spotify only inside the season ([WrappedSeason]), never in manual offline mode, and again
 * by itself when the rules of `WrappedLoader` say so: a "nothing" after a few hours or the next
 * day, a failure later and later, another language at once. The date is the engine's
 * ([rememberCurrentDate]), so a page left open on 31 January loses the chip at midnight by itself.
 */
@Composable
fun rememberWrappedOffer(): State<WrappedStatus.Ready?> {
    val today = rememberCurrentDate()
    val season = WrappedSeason.yearOn(today)
    val offline by SpotifyNetworkPolicy.manual.collectAsState()
    val language = LocalConfiguration.current.locales[0].toLanguageTag()
    LaunchedEffect(season, today, offline, language) {
        if (season == null || offline) return@LaunchedEffect
        while (true) {
            SpotifyWrapped.load(season, today, language)
            val wait = SpotifyWrapped.nextAttemptIn() ?: break
            delay(wait.coerceAtLeast(MIN_RETRY_MS))
        }
    }
    val status by SpotifyWrapped.status.collectAsState()
    // The account the session holds now. Taken on trust from the answer for the first frame (a
    // sign-out empties the answer first, in MainViewModel.logOut), then checked with the session:
    // an answer read for another account is never shown.
    val account by produceState((status as? WrappedStatus.Ready)?.account, status) {
        value = SpotifyWrapped.currentAccount()
    }
    return remember(season, today, language) {
        derivedStateOf {
            (status as? WrappedStatus.Ready)?.takeIf { ready ->
                season != null &&
                    ready.account == account &&
                    ready.language == language &&
                    WrappedSeason.stillShown(ready.year, today) &&
                    ready.stories.isNotEmpty()
            }
        }
    }
}

/** The shortest wait between two tries the page makes by itself. */
private const val MIN_RETRY_MS = 30_000L

/**
 * The chip's own mark: a small sparkle, so it reads as an occasion and not one more filter. In the ink of the chip's
 * word: chosen, the chip is tinted with the accent, and a sparkle of the accent went away in it (G1-36).
 */
@Composable
fun WrappedChipMark() {
    Icon(
        PhosphorIcons.Regular.Sparkle,
        contentDescription = null,
        tint = androidx.compose.material3.LocalContentColor.current,
        modifier = Modifier.size(16.dp),
    )
}

/**
 * The door to the stories at the top of the Wrapped chip, as Spotify's app has it: the year's
 * title, a line and a button over a living background.
 *
 * In the app's own colours (the accent of the artwork playing, or of the Pampa account, or
 * Iris), like the rest of the home: the Wrapped's own colours start inside the stories. The
 * background is the engine's aurora, which stands still with reduced motion and battery saver.
 */
@Composable
fun WrappedHero(year: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val shape = ContinuousCornerShape(FluidRadius.Sheet)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 220.dp)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        FluidLiveBackgroundCanvas(
            background = FluidLiveBackground.Aurora,
            modifier = Modifier.matchParentSize(),
        )
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.wrapped_title, year),
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.wrapped_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
            FluidButton(
                text = stringResource(R.string.wrapped_go),
                onClick = onOpen,
                modifier = Modifier.padding(top = 20.dp),
            )
        }
    }
}
