package dev.pampa.fluidify.wear.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import dev.pampa.fluidify.wear.ui.common.TextNoLargerThan
import dev.pampa.fluidify.wear.ui.theme.WearDimens

/**
 * Whether a screen has too little room above the player for the clock at the listener's font size:
 * a [compact] (192 dp) watch with a large font setting, and one a little bigger ([medium]) with a
 * very large one, whose title was cut through the middle under a clock drawn whole.
 */
@Composable
internal fun isTightClock(compact: Boolean, medium: Boolean): Boolean {
    val scale = LocalDensity.current.fontScale
    return compact && scale >= WearDimens.TightFontScale || medium && scale >= WearDimens.TightFontScaleMedium
}

/**
 * Lays out [content], the clock, at the listener's font scale — but no more than
 * [WearDimens.CompactClockMaxFontScale] when the screen is [tight]. The clock was drawn at scale 1
 * there, whatever the setting, to keep it from pushing the title down onto the transport; the
 * clock is the least needed of the things up there, so it gives a little, not all of what the
 * listener asked for.
 */
@Composable
internal fun PlayerClock(tight: Boolean, content: @Composable () -> Unit) =
    if (tight) TextNoLargerThan(WearDimens.CompactClockMaxFontScale, content) else content()
