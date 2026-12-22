// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import dev.lelonio.square.ui.components.BlurTransformation
import kotlinx.coroutines.runBlocking
import kotlin.math.hypot
import kotlin.math.min
import kotlin.random.Random

/**
 * Covers of more than one colour, made here: a mark on a white ground, a frame round a photograph, half and half.
 *
 * The covers the colours were first tried on were all of one colour, and a rule that only looked at that colour
 * passed on every one of them. Nobody's artwork is in here.
 */
object InventedCovers {
    private const val Side = 128

    private fun hex(value: Long) = Color(0xFF000000 or value)
    private fun mix(a: Color, b: Color, t: Float) = Color(
        a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t,
    )

    /** Drawn on 96 points a side, whatever the bitmap's. */
    private fun draw(at: (Float, Float) -> Color): Bitmap {
        val pixels = IntArray(Side * Side) { at((it % Side) * 96f / Side, (it / Side) * 96f / Side).toArgb() }
        return Bitmap.createBitmap(pixels, Side, Side, Bitmap.Config.ARGB_8888)
    }

    private fun flat(value: Long) = draw { _, _ -> hex(value) }
    private fun mark(ground: Long, mark: Long, x: Float, y: Float, w: Float, h: Float) = draw { px, py ->
        if (px >= x && px < x + w && py >= y && py < y + h) hex(mark) else hex(ground)
    }

    val all: Map<String, () -> Bitmap> = linkedMapOf(
        "bianca" to { flat(0xFFFFFF) },
        "nera" to { flat(0x000000) },
        "bianca, logo rosso" to { mark(0xFAFAFA, 0xE0202A, 36f, 36f, 24f, 24f) },
        "bianca, scritta nera" to { mark(0xF4F4F2, 0x101010, 16f, 42f, 64f, 10f) },
        "nera, logo giallo" to { mark(0x050505, 0xFFD60A, 36f, 36f, 24f, 24f) },
        "nera, logo blu" to { mark(0x050505, 0x1F3FD0, 34f, 34f, 28f, 28f) },
        "gialla" to { flat(0xFFD60A) },
        "pastello rosa" to { draw { _, y -> mix(hex(0xF9D9E4), hex(0xF3C4D6), y / 96f) } },
        "pastello menta" to { draw { x, _ -> mix(hex(0xCFF3E3), hex(0xDDF0FA), x / 96f) } },
        "crema, volto scuro" to { draw { x, y -> if (hypot(x - 48, y - 56) < 22) hex(0x5A3B2B) else hex(0xEFE4CF) } },
        "metà bianca, metà nera" to { draw { x, _ -> if (x < 48) hex(0xFFFFFF) else hex(0x000000) } },
        "metà nera, metà arancio" to { draw { _, y -> if (y < 48) hex(0x0A0A0A) else hex(0xFF7A00) } },
        "cielo e mare" to {
            draw { _, y ->
                if (y < 52) mix(hex(0x9FD0F5), hex(0xE8F4FC), y / 52f) else mix(hex(0x1C5C86), hex(0x0B2B45), (y - 52) / 44f)
            }
        },
        "tramonto" to { draw { _, y -> mix(hex(0x2B1448), hex(0xFF8A3C), y / 96f) } },
        "neon viola e verde" to { draw { x, y -> if (((x / 8).toInt() + (y / 8).toInt()) % 2 == 1) hex(0xB026FF) else hex(0x39FF14) } },
        "rumore" to { Random(7).let { random -> draw { _, _ -> Color(random.nextFloat(), random.nextFloat(), random.nextFloat()) } } },
        "grigia" to { flat(0x808080) },
        "seppia" to { draw { _, y -> mix(hex(0xC9B08A), hex(0x5B4426), y / 96f) } },
        "blu notte" to { draw { _, y -> mix(hex(0x0B1A40), hex(0x060B1C), y / 96f) } },
        "rossa" to { flat(0xD0021B) },
        "verde bosco" to { draw { x, _ -> mix(hex(0x2F5D3A), hex(0x10241A), x / 96f) } },
        "cornice bianca, foto blu" to {
            draw { x, y ->
                if (x >= 14 && x < 82 && y >= 14 && y < 82) mix(hex(0x2A4B8D), hex(0x0E1B3A), y / 96f) else hex(0xFFFFFF)
            }
        },
        "ciano" to { flat(0x00E5FF) },
        "lime" to { flat(0xB6FF00) },
        "foto cupa, luce in un angolo" to { draw { x, y -> mix(hex(0xFFF2D0), hex(0x14110E), min(1f, hypot(x, y) / 46f)) } },
    )

    /** The colour a theme is seeded with, as `ArtworkColor` picks it. */
    fun seed(cover: Bitmap): Color {
        val palette = Palette.from(cover).clearFilters().generate()
        val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch
        return Color(swatch!!.rgb)
    }

    /** The cover as it lies behind the page: `AppBackdrop`'s own blur, at its own size. */
    fun wash(cover: Bitmap): Bitmap =
        runBlocking { BlurTransformation(radius = 14, passes = 2).transform(cover, coil.size.Size.ORIGINAL) }
}
