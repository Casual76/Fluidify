package dev.pampa.fluidify.wear.system

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders.CONTENT_SCALE_MODE_CROP
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.VERTICAL_ALIGN_CENTER
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.layout.androidImageResource
import androidx.wear.protolayout.layout.basicImage
import androidx.wear.protolayout.layout.box
import androidx.wear.protolayout.layout.column
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.layout.inlineImageResource
import androidx.wear.protolayout.layout.row
import androidx.wear.protolayout.layout.spacer
import androidx.wear.protolayout.material3.ButtonColors
import androidx.wear.protolayout.material3.ButtonDefaults.filledButtonColors
import androidx.wear.protolayout.material3.CircularProgressIndicatorDefaults
import androidx.wear.protolayout.material3.ProgressIndicatorColors
import androidx.wear.protolayout.material3.circularProgressIndicator
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.PrimaryLayoutMargins.Companion.DEFAULT_PRIMARY_LAYOUT_MARGIN
import androidx.wear.protolayout.material3.PrimaryLayoutMargins.Companion.MIN_PRIMARY_LAYOUT_MARGIN
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.material3.iconButton
import androidx.wear.protolayout.material3.iconEdgeButton
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.background
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.modifiers.clip
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.LayoutColor
import androidx.wear.protolayout.types.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.types.layoutString
import dev.antigravity.fluidengine.wear.tiles.fluidTileColors
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.playback.NowPlaying
import dev.pampa.fluidify.wear.ui.theme.FluidifyWearBrand

/**
 * What the tile shows, read from the same state the player reads.
 *
 * Built from [NowPlaying] rather than the phone's last snapshot alone, so a
 * press on the tile shows its result at once (the remote's guess) instead of
 * after the round trip to the phone.
 */
data class PlayerTileModel(
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val liked: Boolean?,
    val trackUri: String?,
    val coverKey: String?,
    /** Where the song was at [sampledAtEpochMs]; with [durationMs], what the ring draws. */
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val sampledAtEpochMs: Long = 0,
    /** What plays next, so a press on "next" can show it before the phone answers. */
    val next: Next? = null,
) {
    val isEmpty: Boolean get() = trackUri == null

    /** Only songs go in Liked Songs: an episode or a file on the phone has no heart to fill. */
    val likeable: Boolean get() = trackUri?.startsWith("spotify:track:") == true

    data class Next(val title: String, val artist: String, val trackUri: String, val coverKey: String?, val durationMs: Long)

    /** How far the song is, 0..1, at the moment the model was made. */
    val progress: Float get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /**
     * What the tile should show right after [click], before the phone has said anything: the
     * renderer asks for a new layout the moment it is pressed, and a tile that redrew the old song
     * after "next" is exactly what made the skip buttons look as if they had not worked.
     */
    fun afterClick(click: String, nowMs: Long = System.currentTimeMillis()): PlayerTileModel = when (click) {
        TileActions.TOGGLE -> copy(
            isPlaying = !isPlaying,
            positionMs = positionAt(nowMs),
            sampledAtEpochMs = nowMs,
        )
        TileActions.NEXT -> next?.let {
            copy(
                title = it.title,
                artist = it.artist,
                trackUri = it.trackUri,
                coverKey = it.coverKey,
                liked = null,
                positionMs = 0,
                durationMs = it.durationMs,
                sampledAtEpochMs = nowMs,
                next = null,
            )
        } ?: copy(positionMs = 0, sampledAtEpochMs = nowMs)
        TileActions.PREVIOUS -> copy(positionMs = 0, sampledAtEpochMs = nowMs)
        TileActions.LIKE -> copy(liked = true)
        else -> this
    }

    private fun positionAt(nowMs: Long): Long =
        if (!isPlaying) positionMs else (positionMs + (nowMs - sampledAtEpochMs).coerceAtLeast(0)).coerceAtMost(durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)

    companion object {
        fun from(now: NowPlaying, nowMs: Long = System.currentTimeMillis()): PlayerTileModel {
            val snapshot = now.snapshot
            val track = snapshot?.track
            val next = snapshot?.nextTrack
            return PlayerTileModel(
                title = track?.title.orEmpty(),
                artist = track?.artist.orEmpty(),
                isPlaying = snapshot != null && (snapshot.isPlaying || snapshot.playWhenReady),
                liked = snapshot?.liked,
                trackUri = track?.uri,
                coverKey = track?.artKey,
                positionMs = now.positionAt(nowMs),
                durationMs = track?.durationMs ?: 0,
                sampledAtEpochMs = nowMs,
                next = next?.let { Next(it.title, it.artist, it.uri, it.artKey ?: snapshot.nextArtKey, it.durationMs) },
            )
        }
    }
}

/** The tile's presses, handed in so a test can lay the tile out without a service. */
interface PlayerTileClicks {
    val open: Clickable
    val previous: Clickable
    val toggle: Clickable
    val next: Clickable
    val like: Clickable
    val resume: Clickable
}

/**
 * The player as a tile, after the Spotify watch app's — the song, the artist, the three transport
 * buttons and the heart on the bottom edge — and after the player's own look: the cover, blurred
 * and darkened, fills the tile behind translucent buttons, the sharp cover is the play button, and
 * the song's progress runs around the edge, leaving the top for the title as the player leaves it
 * for the clock. The ring is worked out by the renderer from the time, so it moves while the tile
 * is on screen without the tile asking to be redrawn.
 */
fun MaterialScope.playerTileLayout(
    model: PlayerTileModel,
    clicks: PlayerTileClicks,
    cover: ByteArray?,
    coverSizePx: Int = COVER_PX,
    backdrop: ByteArray? = null,
): LayoutElement {
    if (model.isEmpty) return emptyTileLayout(clicks)
    val sizes = TileSizes.of(deviceConfiguration.screenWidthDp.toFloat())
    val playLabel = context.getString(if (model.isPlaying) R.string.pause else R.string.play)
    val content = primaryLayout(
        // The artist under the title, as in the player: on the buttons' side it was closer to the
        // cover than to the name it belongs to, the more so the bigger the watch.
        titleSlot = {
            val title = text(model.title.layoutString, maxLines = 1, color = colorScheme.onSurface)
            val artist = text(
                model.artist.layoutString,
                typography = Typography.BODY_SMALL,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            // With very large text two lines leave the buttons less than their own height on a small watch.
            val roomForBoth = deviceConfiguration.fontScale < LARGE_FONT_SCALE || deviceConfiguration.screenWidthDp >= COMPACT_SCREEN_DP
            if (roomForBoth) column(title, artist, horizontalAlignment = HORIZONTAL_ALIGN_CENTER) else title
        },
        mainSlot = {
            row(
                transportButton(clicks.previous, R.drawable.ic_tile_previous, context.getString(R.string.previous), sizes.side),
                spacer(width = dp(sizes.gap.toFloat())),
                centreButton(model, clicks.toggle, cover, coverSizePx, playLabel, sizes.centre),
                spacer(width = dp(sizes.gap.toFloat())),
                transportButton(clicks.next, R.drawable.ic_tile_next, context.getString(R.string.next), sizes.side),
                verticalAlignment = VERTICAL_ALIGN_CENTER,
            )
        },
        // Only for a song: an episode or a file on the phone has nothing for a heart to do.
        bottomSlot = if (!model.likeable) null else ({
            val liked = model.liked == true
            iconEdgeButton(
                onClick = clicks.like,
                // The same glass either way; a liked song lights the heart, not the whole edge.
                colors = if (liked) glassButtonColors(icon = colorScheme.primary) else glassButtonColors(),
                modifier = LayoutModifier.contentDescription(
                    context.getString(if (liked) R.string.unlike else R.string.like),
                ),
            ) {
                icon(
                    imageResource(androidImageResource(if (liked) R.drawable.ic_tile_heart_fill else R.drawable.ic_tile_heart)),
                    protoLayoutResourceId = if (liked) "heart_fill" else "heart",
                )
            }
        }),
        onClick = clicks.open,
        // Without a bottom slot the layout keeps wider sides for the main one, and the row of
        // buttons, which is as wide as it can be, lost the end of "next" to them.
        margins = if (model.likeable) DEFAULT_PRIMARY_LAYOUT_MARGIN else MIN_PRIMARY_LAYOUT_MARGIN,
    )
    val layers = listOfNotNull(
        backdrop?.let { bytes ->
            protoLayoutScope.basicImage(
                imageResource(inlineImage = inlineImageResource(bytes, BACKDROP_INLINE_PX, BACKDROP_INLINE_PX)),
                width = expand(),
                height = expand(),
                protoLayoutResourceId = "backdrop_${model.coverKey}",
                contentScaleMode = CONTENT_SCALE_MODE_CROP,
            )
        },
        progressRing(model),
        content,
    )
    return box(*layers.toTypedArray(), width = expand(), height = expand())
}

/**
 * The song's progress around the edge, in two arcs: open at the top for the title and at the
 * bottom for the edge button (see [RingHalves]). The first half of the song fills the right arc
 * downwards, the second the left one upwards, so the progress still goes round clockwise. Live
 * while playing: the renderer computes it from the platform's clock every second.
 */
private fun MaterialScope.progressRing(model: PlayerTileModel): LayoutElement {
    val live = if (model.isPlaying) LiveProgress.expression(model.positionMs, model.sampledAtEpochMs, model.durationMs) else null
    val (right, left) = RingHalves.split(model.progress)
    // Open at the bottom for the heart, and nearly closed where there is none.
    val bottomHalfGap = if (model.likeable) {
        RingHalves.bottomGapDegrees(deviceConfiguration.screenWidthDp.toFloat()) / 2f
    } else {
        CLOSED_HALF_GAP_DEGREES
    }
    val topHalfGap = RING_GAP_DEGREES / 2f
    fun arc(progress: Float, index: Int, start: Float, end: Float) = circularProgressIndicator(
        staticProgress = progress,
        dynamicProgress = live?.let { LiveProgress.half(it, index) },
        startAngleDegrees = start,
        endAngleDegrees = end,
        strokeWidth = CircularProgressIndicatorDefaults.SMALL_STROKE_WIDTH,
        colors = ProgressIndicatorColors(colorScheme.primary, TRACK.argb),
        size = expand(),
    )
    return box(
        arc(right, 0, topHalfGap, 180f - bottomHalfGap),
        arc(left, 1, 180f + bottomHalfGap, 360f - topHalfGap),
        width = expand(),
        height = expand(),
    )
}

private fun MaterialScope.emptyTileLayout(clicks: PlayerTileClicks): LayoutElement = primaryLayout(
    titleSlot = { text(context.getString(R.string.app_name).layoutString) },
    mainSlot = {
        text(
            context.getString(R.string.nothing_playing).layoutString,
            typography = Typography.BODY_MEDIUM,
            color = colorScheme.onSurfaceVariant,
            maxLines = 2,
        )
    },
    bottomSlot = {
        textEdgeButton(onClick = clicks.resume, colors = glassButtonColors()) { text(context.getString(R.string.resume).layoutString) }
    },
    onClick = clicks.open,
)

/** A translucent white over the backdrop: the tile's stand-in for the player's glass. */
private fun glassButtonColors(icon: LayoutColor = Color.White.toArgb().argb): ButtonColors {
    val white = Color.White.toArgb().argb
    return ButtonColors(GLASS.argb, icon, white, white)
}

private fun MaterialScope.transportButton(onClick: Clickable, drawable: Int, label: String, size: Float): LayoutElement =
    iconButton(
        onClick = onClick,
        iconContent = { icon(imageResource(androidImageResource(drawable)), protoLayoutResourceId = "icon_$drawable") },
        modifier = LayoutModifier.contentDescription(label),
        width = dp(size.toFloat()),
        height = dp(size.toFloat()),
        colors = glassButtonColors(),
    )

private fun MaterialScope.centreButton(
    model: PlayerTileModel,
    onClick: Clickable,
    cover: ByteArray?,
    coverSizePx: Int,
    label: String,
    size: Float,
): LayoutElement {
    val glyph = if (model.isPlaying) R.drawable.ic_tile_pause else R.drawable.ic_tile_play
    if (cover == null || model.coverKey == null) {
        return iconButton(
            onClick = onClick,
            iconContent = { icon(imageResource(androidImageResource(glyph)), protoLayoutResourceId = "icon_$glyph") },
            modifier = LayoutModifier.contentDescription(label),
            width = dp(size.toFloat()),
            height = dp(size.toFloat()),
            colors = filledButtonColors(),
        )
    }
    return box(
        protoLayoutScope.basicImage(
            imageResource(inlineImage = inlineImageResource(cover, coverSizePx, coverSizePx)),
            width = dp(size.toFloat()),
            height = dp(size.toFloat()),
            protoLayoutResourceId = "cover_${model.coverKey}",
            modifier = LayoutModifier.clip(size * CENTRE_CORNER_FRACTION),
        ),
        box(
            icon(
                imageResource(androidImageResource(glyph)),
                protoLayoutResourceId = "icon_$glyph",
                tintColor = Color.White.toArgb().argb,
            ),
            width = dp(size.toFloat()),
            height = dp(size.toFloat()),
            modifier = LayoutModifier.background(SCRIM.argb).clip(size * CENTRE_CORNER_FRACTION),
            horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
            verticalAlignment = VERTICAL_ALIGN_CENTER,
        ),
        width = dp(size.toFloat()),
        height = dp(size.toFloat()),
        modifier = LayoutModifier.clickable(onClick).contentDescription(label),
    )
}

/**
 * The app's palette for the Tile rendered by Wear OS: the cover's own colour ([accent]), lifted
 * until it reads on black, as in the player. Without one, the brand's indigo: the empty tile, and a
 * song whose cover was never read in this process. A song with no cover of its own is not that: like
 * the player it keeps the colour of the song before (see [CoverImages.accent]).
 */
fun fluidifyTileColors(accent: Color? = null): ColorScheme = fluidTileColors(
    brand = accent?.let { FluidifyWearBrand.copy(light = it, dark = it, poles = null) } ?: FluidifyWearBrand,
).scheme

internal const val COVER_PX = 160

/** Text this much larger than usual, on a screen this narrow, leaves room for the title alone. */
private const val LARGE_FONT_SCALE = 1.5f
private const val COMPACT_SCREEN_DP = 210

/** The cover's corners against its side: 22 dp on the 80 dp cover. */
private const val CENTRE_CORNER_FRACTION = 22f / 80f

/** Black at 35%: enough for the white mark to read on a bright cover, not so much it hides it. */
private const val SCRIM = 0x59000000

/** White at 16%: a button that is there without covering the backdrop. */
private const val GLASS = 0x29FFFFFF

/** White at 14%: the ring's track. */
private const val TRACK = 0x24FFFFFF

/** The top of the ring left open for the title, as the player leaves it for the clock. */
private const val RING_GAP_DEGREES = 64f

/** Between the ends of the two arcs with nothing in between: room for their round caps. */
private const val CLOSED_HALF_GAP_DEGREES = 2.5f

/** The backdrop's pixels; see [CoverImages.backdrop]. */
private const val BACKDROP_INLINE_PX = 48

/**
 * The transport row's sizes for a [screen][of] that wide: 52 + 8 + 80 + 8 + 52 dp on a 240 dp
 * watch, which is 200 dp and ran off a 192 dp one. Below 240 the side buttons and the gaps scale
 * with the screen (the sides never under 48 dp, the smallest a thumb is asked to hit) and the cover takes what room is left.
 */
internal data class TileSizes(val side: Float, val centre: Float, val gap: Float) {
    companion object {
        fun of(screenWidthDp: Float): TileSizes {
            val scale = (screenWidthDp / REFERENCE_DP).coerceIn(MIN_SCALE, 1f)
            val side = (SIDE_DP * scale).coerceAtLeast(MIN_SIDE_DP)
            val gap = GAP_DP * scale
            // The cover takes what is left of the row, up to its full size.
            val room = screenWidthDp * ROW_FRACTION - 2 * side - 2 * gap
            return TileSizes(side = side, centre = room.coerceIn(MIN_CENTRE_DP, CENTRE_DP), gap = gap)
        }

        private const val REFERENCE_DP = 240f

        /** How much of the screen's width the main slot leaves the row, at the row's height. */
        private const val ROW_FRACTION = 0.84f
        private const val MIN_CENTRE_DP = 52f
        private const val MIN_SCALE = 0.7f
        private const val SIDE_DP = 52f
        private const val CENTRE_DP = 80f
        private const val GAP_DP = 8f
        private const val MIN_SIDE_DP = 48f
    }
}
