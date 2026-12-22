// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * The forty covers the player's second reviewer tried the colours on (REV-LETTORE-A2.md): made up as well, and not by
 * who wrote the rules. Portraits, stripes, neon, a small photograph on white: with soft edges and a little grain.
 */
object ReviewersCovers {
    private const val Side = 96

    private fun h(v: Int) = doubleArrayOf(((v shr 16) and 255) / 255.0, ((v shr 8) and 255) / 255.0, (v and 255) / 255.0)
    private fun mix(a: DoubleArray, b: DoubleArray, t: Double) = DoubleArray(3) { a[it] + (b[it] - a[it]) * t.coerceIn(0.0, 1.0) }
    private fun soft(from: Double, to: Double, x: Double): Double {
        val t = ((x - from) / (to - from)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }
    private fun disc(x: Double, y: Double, cx: Double, cy: Double, r: Double, s: Double = .03) = 1 - soft(r - s, r + s, hypot(x - cx, y - cy))
    private fun rect(x: Double, y: Double, x0: Double, y0: Double, x1: Double, y1: Double) = if (x in x0..x1 && y in y0..y1) 1.0 else 0.0

    private val drawn: Map<String, (Double, Double) -> DoubleArray> = linkedMapOf(
        "ritratto su bianco" to { x, y ->
            mix(mix(h(0xF6F5F2), h(0xD9A98A), disc(x, y, .5, .42, .2)), h(0x23344F), soft(.62, .7, y - .12 * cos((x - .5) * 6)))
        },
        "bianca, bollo arancio" to { x, y -> mix(h(0xFCFCFC), h(0xF26A1B), disc(x, y, .78, .78, .09, .01)) },
        "bianca, riga blu" to { x, y -> mix(h(0xFFFFFF), h(0x0A3CFF), rect(x, y, 0.0, .46, 1.0, .54)) },
        "nera, neon rosa" to { x, y -> mix(h(0x060608), h(0xFF2E93), rect(x, y, .15, .44, .85, .5)) },
        "nera, scritta verde" to { x, y -> mix(h(0x000000), h(0x1ED760), rect(x, y, .1, .1, .45, .18)) },
        "nera, luna blu" to { x, y -> mix(h(0x030409), h(0x2A49E8), disc(x, y, .5, .5, .26)) },
        "nera, viola fumo" to { x, y -> mix(h(0x050308), h(0x6A1FB8), exp(-((x - .35).pow(2) + (y - .6).pow(2)) * 14)) },
        "spiaggia al tramonto" to { _, y ->
            if (y < .55) mix(h(0x3D2C6B), h(0xFFB25E), y / .55) else mix(h(0x7A4B43), h(0x1A1522), (y - .55) / .45)
        },
        "campo di grano" to { _, y ->
            if (y < .45) mix(h(0x7DB9E8), h(0xD7ECF8), y / .45) else mix(h(0xE3B341), h(0x8A6414), (y - .45) / .55)
        },
        "bosco nella nebbia" to { x, y -> mix(h(0xC9D3D0), h(0x24382E), soft(.2, .9, y) * (.6 + .4 * abs(sin(x * 22)))) },
        "neve e rosso" to { x, y -> mix(mix(h(0xEEF3F7), h(0xB8C7D6), y), h(0xC8102E), rect(x, y, .42, .5, .52, .85)) },
        "città di notte" to { x, y ->
            mix(mix(h(0x070B18), h(0x1B2440), y), h(0xFFC861),
                if (Random((x * 40).toInt() * 97 + (y * 40).toInt()).nextDouble() > .9 && y > .35) 1.0 else 0.0)
        },
        "fuoco" to { x, y -> mix(h(0x120300), h(0xFF7A00), (1 - y) * 0.1 + exp(-((x - .5).pow(2) * 10 + (y - .75).pow(2) * 5))) },
        "oceano dall'alto" to { x, y -> mix(h(0x0F7C8C), h(0xF0EAD8), soft(.55, .62, x + .08 * sin(y * 12))) },
        "cartone animato" to { x, y ->
            mix(mix(h(0x3EC1FF), h(0xFFE03A), disc(x, y, .5, .55, .3, .005)), h(0xE8352E), rect(x, y, 0.0, .85, 1.0, 1.0))
        },
        "quattro quadri" to { x, y ->
            if (x < .5) (if (y < .5) h(0xE63946) else h(0xF1FAEE)) else (if (y < .5) h(0x457B9D) else h(0x1D3557))
        },
        "strisce arcobaleno" to { x, _ ->
            h(listOf(0xE40303, 0xFF8C00, 0xFFED00, 0x008026, 0x24408E, 0x732982)[min(5, (x * 6).toInt())])
        },
        "bianco e nero, volto" to { x, y -> mix(h(0x0D0D0D), h(0xE8E8E8), disc(x, y, .55, .45, .27, .12)) },
        "seppia chiara" to { x, y -> mix(h(0xEADBC0), h(0x8C6A45), disc(x, y, .4, .6, .3, .2)) },
        "rosa e oro" to { x, y -> mix(h(0xF7C5CC), h(0xCC9A2E), soft(.3, .7, x * .6 + y * .4)) },
        "lavanda" to { _, y -> mix(h(0xC8B6FF), h(0xE7DDFF), y) },
        "salvia" to { x, _ -> mix(h(0xA3B18A), h(0x588157), x) },
        "azzurro pallido, nero" to { x, y -> mix(h(0xBFE3F5), h(0x08080A), soft(.48, .52, x + y - .5)) },
        "mattone e panna" to { x, y -> mix(h(0xA63D2F), h(0xF4E9D8), rect(x, y, .2, .2, .8, .8)) },
        "cornice nera, foto gialla" to { x, y -> mix(h(0x080808), h(0xFFCF33), rect(x, y, .15, .15, .85, .85)) },
        "cornice crema, foto verde" to { x, y -> mix(h(0xF5EFE0), h(0x145A32), rect(x, y, .22, .22, .78, .78)) },
        "blu elettrico pieno" to { _, _ -> h(0x0033FF) },
        "blu e bianco, onde" to { x, y -> mix(h(0x0A2A8C), h(0xFFFFFF), soft(.35, .65, .5 + .5 * sin(y * 20 + sin(x * 6) * 2))) },
        "bordeaux scuro" to { _, y -> mix(h(0x3A0710), h(0x18040A), y) },
        "verde acido e nero" to { x, _ -> mix(h(0x0A0A0A), h(0xC6FF1A), soft(.7, .72, x)) },
        "magenta e ciano" to { x, _ -> mix(h(0xFF00AA), h(0x00D5FF), x) },
        "arancio pastello" to { _, y -> mix(h(0xFFD3A8), h(0xFFB88A), y) },
        "grigio cemento" to { x, y -> mix(h(0x9A9A98), h(0x6E6E70), .5 + .5 * sin(x * 9) * cos(y * 7)) },
        "marrone caffè" to { x, y -> mix(h(0x4B2E20), h(0x9C6B43), disc(x, y, .5, .5, .3, .1)) },
        "alba sul lago" to { _, y -> mix(h(0xF9C5A7), h(0x6C8EBF), y) },
        "bianca, foto scura piccola" to { x, y -> mix(h(0xF9F9F9), h(0x111418), rect(x, y, .3, .3, .7, .7)) },
        "petrolio, sole" to { x, y -> mix(h(0x06363D), h(0xFFF3C4), disc(x, y, .7, .25, .1, .02)) },
        "viola pieno" to { _, _ -> h(0x5B2A9D) },
        "rosso e nero" to { _, y -> mix(h(0xD10A11), h(0x0B0B0B), soft(.45, .55, y)) },
        "neon su viola" to { x, y -> mix(h(0x1B0036), h(0x00FFC6), rect(x, y, .3, .3, .36, .7) + rect(x, y, .6, .3, .66, .7)) },
    )

    /** Nine points of the drawing to each of the bitmap's, as a picture is made smaller. */
    private fun bitmap(at: (Double, Double) -> DoubleArray): Bitmap {
        val pixels = IntArray(Side * Side) { index ->
            val sum = DoubleArray(3)
            for (dy in 0..2) for (dx in 0..2) {
                val colour = at((index % Side + (dx + .5) / 3) / Side, (index / Side + (dy + .5) / 3) / Side)
                for (k in 0..2) sum[k] += colour[k] / 9
            }
            sum.fold(0xFF) { all, one -> (all shl 8) or (one.coerceIn(0.0, 1.0) * 255).roundToInt() }
        }
        return Bitmap.createBitmap(pixels, Side, Side, Bitmap.Config.ARGB_8888)
    }

    val all: Map<String, () -> Bitmap> = drawn.mapValues { (_, at) -> { bitmap(at) } }
}
