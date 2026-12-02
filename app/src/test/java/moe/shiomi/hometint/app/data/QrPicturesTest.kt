// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import kotlin.random.Random
import moe.shiomi.hometint.format.QrCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Payment codes read from pictures (ZXing) and drawn again from their text (:format's QrCode), on the JVM. */
class QrPicturesTest {
    private val texts = listOf(
        "wxp://f2f0abcdEFGH1234567890",
        "https://qr.alipay.com/fkx19876abcdefghijklmn",
        // (An EMVCo merchant code: spaces and a merchant name in UTF-8.)
        "00020101021226580014BR.GOV.BCB.PIX0136123e4567-e12b-12d1-a456-4266554400005204000053039865802BR5913Fulano de Tal6008BRASILIA62070503***6304ABCD",
        "汐見未央の支払いコード 微信收款",
        "x".repeat(1000),
    )

    private fun lum(r: QrPictures.Raster) = QrPictures.luminance(r.pixels)

    @Test
    fun drawnCodesReadBack() {
        for (t in texts) {
            val r = QrPictures.raster(t, 600)
            assertEquals(t.take(20), setOf(t), QrPictures.decode(lum(r), r.side, r.side))
            assertEquals(t, QrPictures.single(lum(r), r.side, r.side))
        }
    }

    @Test
    fun drawnAsTheStandardAsks() {
        val t = texts[1]
        val q = QrCode.encode(t, QrCode.Ecl.L)
        val r = QrPictures.raster(t, 512)
        val modules = q.size + 2 * QrPictures.QUIET
        val scale = 512 / modules
        // Whole pixels a module, the quiet zone included, no larger than asked.
        assertEquals(modules * scale, r.side)
        assertTrue(r.side <= 512)
        fun px(x: Int, y: Int) = r.pixels[y * r.side + x]
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        assertTrue(r.pixels.all { it == black || it == white })
        // The quiet zone is light; the finder pattern's corner module, just inside it, is dark.
        for (i in 0 until QrPictures.QUIET * scale) {
            assertEquals(white, px(i, i))
            assertEquals(white, px(r.side - 1 - i, i))
        }
        val corner = QrPictures.QUIET * scale
        assertEquals(black, px(corner, corner))
        assertEquals(black, px(corner + scale - 1, corner + scale - 1))
        // Each module is the encoder's.
        for (y in 0 until q.size) for (x in 0 until q.size) {
            assertEquals("module $x,$y", if (q.dark(x, y)) black else white, px((x + QrPictures.QUIET) * scale + scale / 2, (y + QrPictures.QUIET) * scale + scale / 2))
        }
        // Too small a target still draws one pixel a module.
        assertEquals(modules, QrPictures.raster(t, 10).side)
    }

    @Test
    fun codesInPictures() {
        // Light modules on dark (inverted), and dark modules on a transparent background: both read.
        val t = texts[0]
        val r = QrPictures.raster(t, 300)
        val inverted = r.pixels.map { it xor 0x00FFFFFF }.toIntArray()
        assertEquals(t, QrPictures.single(QrPictures.luminance(inverted), r.side, r.side))
        val transparent = r.pixels.map { if (it == 0xFFFFFFFF.toInt()) 0x00000000 else it }.toIntArray()
        assertEquals(t, QrPictures.single(QrPictures.luminance(transparent), r.side, r.side))
        // A code inside a larger picture (a screenshot: grey around it, off centre).
        val w = 900
        val h = 1400
        val shot = IntArray(w * h) { 0xFFEEEEEE.toInt() }
        for (y in 0 until r.side) System.arraycopy(r.pixels, y * r.side, shot, (y + 500) * w + 200, r.side)
        assertEquals(t, QrPictures.single(QrPictures.luminance(shot), w, h))
    }

    @Test
    fun noCodeOrSeveral() {
        // A photo-like picture with no code in it: nothing.
        val rnd = Random(7)
        val w = 400
        val h = 300
        val noise = IntArray(w * h) { i -> val v = ((i % w) * 255 / w + rnd.nextInt(40)).coerceIn(0, 255); (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        assertEquals(emptySet<String>(), QrPictures.decode(QrPictures.luminance(noise), w, h))
        assertNull(QrPictures.single(QrPictures.luminance(noise), w, h))
        assertEquals(emptySet<String>(), QrPictures.decode(ByteArray(w * h) { -1 }, w, h))
        // Two different codes side by side: not one code, so it stays a picture.
        val a = QrPictures.raster(texts[0], 300)
        val b = QrPictures.raster(texts[1], 300)
        val side = maxOf(a.side, b.side)
        val both = IntArray(side * 2 * side) { 0xFFFFFFFF.toInt() }
        for (y in 0 until a.side) System.arraycopy(a.pixels, y * a.side, both, y * side * 2, a.side)
        for (y in 0 until b.side) System.arraycopy(b.pixels, y * b.side, both, y * side * 2 + side, b.side)
        val found = QrPictures.decode(QrPictures.luminance(both), side * 2, side)
        assertEquals(setOf(texts[0], texts[1]), found)
        assertNull(QrPictures.single(QrPictures.luminance(both), side * 2, side))
    }

    @Test
    fun luminanceOnWhite() {
        val l = QrPictures.luminance(intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0x00000000, 0x80000000.toInt(), 0xFFFF0000.toInt()))
        assertEquals(listOf(0, 255, 255, 127, 76), l.map { it.toInt() and 0xFF })
    }
}
