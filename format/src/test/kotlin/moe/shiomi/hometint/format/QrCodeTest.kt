// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.decoder.Decoder
import com.google.zxing.qrcode.decoder.QRCodeDecoderMetaData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** QrCode against the standard's own numbers and against ZXing, which must read every symbol back without a correction. */
class QrCodeTest {
    /** [q] read by ZXing module by module: its text, with no error corrected, not mirrored, at its level. */
    private fun read(q: QrCode): String {
        val bits = BitMatrix(q.size)
        for (y in 0 until q.size) for (x in 0 until q.size) if (q.dark(x, y)) bits.set(x, y)
        val r = Decoder().decode(bits)
        assertEquals("errors corrected in v${q.version}-${q.ecl}", 0, r.errorsCorrected)
        assertFalse("read mirrored", (r.other as? QRCodeDecoderMetaData)?.isMirrored == true)
        assertEquals(q.ecl.name, r.ecLevel)
        return r.text
    }

    /** [q] drawn as a picture ([scale] px a module, the 4-module quiet zone) and found in it by ZXing. */
    private fun scan(q: QrCode, scale: Int = 3, pure: Boolean = true): String {
        val side = (q.size + 8) * scale
        val pixels = IntArray(side * side) { -1 }
        for (y in 0 until q.size) for (x in 0 until q.size) if (q.dark(x, y)) {
            for (dy in 0 until scale) for (dx in 0 until scale) pixels[((y + 4) * scale + dy) * side + (x + 4) * scale + dx] = 0xFF000000.toInt()
        }
        val hints = if (pure) mapOf(DecodeHintType.PURE_BARCODE to true) else mapOf(DecodeHintType.TRY_HARDER to true)
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels))), hints).text
    }

    /** The format bits as they stand in the symbol, both copies, in the order ZXing reads them (bit 14 first). */
    private fun formatCopies(q: QrCode): Pair<Int, Int> {
        var a = 0
        fun take(x: Int, y: Int, into: Int) = (into shl 1) or (if (q.dark(x, y)) 1 else 0)
        for (x in 0..5) a = take(x, 8, a)
        a = take(7, 8, a); a = take(8, 8, a); a = take(8, 7, a)
        for (y in 5 downTo 0) a = take(8, y, a)
        var b = 0
        for (y in q.size - 1 downTo q.size - 7) b = take(8, y, b)
        for (x in q.size - 8 until q.size) b = take(x, 8, b)
        return a to b
    }

    /** The version bits in the top-right block, as ZXing reads them (bit 17 first). */
    private fun versionCopy(q: QrCode): Int {
        var v = 0
        for (y in 5 downTo 0) for (x in q.size - 9 downTo q.size - 11) v = (v shl 1) or (if (q.dark(x, y)) 1 else 0)
        return v
    }

    /** [value] modulo [generator], as polynomials over GF(2). */
    private fun mod2(value: Int, generator: Int): Int {
        var v = value
        val top = 31 - Integer.numberOfLeadingZeros(generator)
        while (v != 0 && 31 - Integer.numberOfLeadingZeros(v) >= top) v = v xor (generator shl (31 - Integer.numberOfLeadingZeros(v) - top))
        return v
    }

    @Test
    fun formatAndVersionBitsAreTheStandardsCodewords() {
        for (ecl in QrCode.Ecl.entries) for (mask in 0..7) {
            val f = QrCode.formatBits(ecl, mask)
            assertEquals((ecl.bits shl 3) or mask, (f xor 0x5412) ushr 10)
            assertEquals(0, mod2(f xor 0x5412, 0x537))
        }
        // (ISO/IEC 18004 table C.1.)
        assertEquals(0x5412, QrCode.formatBits(QrCode.Ecl.M, 0))
        assertEquals(0x662F, QrCode.formatBits(QrCode.Ecl.L, 4))
        assertEquals(0x355F, QrCode.formatBits(QrCode.Ecl.Q, 0))
        assertEquals(0x083B, QrCode.formatBits(QrCode.Ecl.H, 7))
        for (v in 7..40) {
            val bits = QrCode.versionBits(v)
            assertEquals(v, bits ushr 12)
            assertEquals(0, mod2(bits, 0x1F25))
        }
        // (Table D.1.)
        assertEquals(0x07C94, QrCode.versionBits(7))
        assertEquals(0x28C69, QrCode.versionBits(40))
    }

    @Test
    fun paymentCodesReadBack() {
        val payloads = listOf(
            "wxp://f2f0Xyz1234567890abcdefGHIJKLmnop",
            "https://qr.alipay.com/fkx12345abcde",
            "https://example.com/支付?收款人=汐見未央&金额=12.5",
            "支付宝收款码：汐見未央",
            "a",
            "",
            (0 until 600).map { ('!' + it % 94) }.joinToString(""),
            "0002010102115802CN5913HomeTint6007Beijing6304ABCD",
        )
        for (text in payloads) {
            val q = QrCode.encode(text)
            assertEquals(QrCode.Ecl.L, q.ecl)
            assertEquals(17 + 4 * q.version, q.size)
            assertEquals(text, read(q))
            assertEquals(text, scan(q))
            // (Found by its finder patterns as a camera would, too.)
            if (q.version <= 10) assertEquals(text, scan(q, scale = 4, pure = false))
        }
        // The smallest version that holds it: a short link fits in version 2 or 3 at level M.
        assertTrue(QrCode.encode("https://qr.alipay.com/fkx12345abcde").version <= 3)
        assertEquals(1, QrCode.encode("a").version)
    }

    @Test
    fun everyVersionAndLevelReadsBackAtItsBoundaries() {
        for (ecl in QrCode.Ecl.entries) for (v in 1..40) {
            val n = QrCode.capacity(v, ecl)
            // (Bytes of every value, so the codewords are not all alike.)
            val full = ByteArray(n) { ((it * 31 + v) % 95 + 32).toByte() }
            val q = QrCode.encode(full, ecl)
            assertEquals("capacity of v$v-$ecl", v, q.version)
            assertEquals(String(full, Charsets.US_ASCII), read(q))
            val (a, b) = formatCopies(q)
            assertEquals(QrCode.formatBits(ecl, q.mask), a)
            assertEquals(a, b)
            if (v >= 7) assertEquals(QrCode.versionBits(v), versionCopy(q))
            if (v < 40) assertEquals(v + 1, QrCode.encode(full + 'x'.code.toByte(), ecl).version)
        }
        // (The table's numbers: version 1-M holds 14 bytes, 40-L 2953, 40-M 2331, 40-H 1273.)
        assertEquals(14, QrCode.capacity(1, QrCode.Ecl.M))
        assertEquals(2953, QrCode.MAX_BYTES)
        assertEquals(2331, QrCode.capacity(40, QrCode.Ecl.M))
        assertEquals(1273, QrCode.capacity(40, QrCode.Ecl.H))
    }

    @Test
    fun everyMaskReadsBack() {
        val text = "https://qr.alipay.com/fkx12345abcde?v=" + "x".repeat(150)
        val masks = (0..7).map { m ->
            val q = QrCode.encode(text.toByteArray(), QrCode.Ecl.Q, m)
            assertEquals(m, q.mask)
            assertEquals(text, read(q))
            assertEquals(QrCode.formatBits(QrCode.Ecl.Q, m), formatCopies(q).first)
            q
        }
        // The one chosen is one of them (the lowest penalty), and the same text always gives the same symbol.
        val best = QrCode.encode(text, QrCode.Ecl.Q)
        val same = masks[best.mask]
        assertTrue((0 until best.size).all { y -> (0 until best.size).all { x -> best.dark(x, y) == same.dark(x, y) } })
        assertFalse(best.dark(-1, 0) || best.dark(0, best.size))
    }

    @Test
    fun tooLongIsRefused() {
        val tooLong = "a".repeat(QrCode.MAX_BYTES + 1)
        assertTrue(runCatching { QrCode.encode(tooLong, QrCode.Ecl.L) }.exceptionOrNull() is IllegalArgumentException)
        assertFalse(QrCode.fits("a".repeat(2332), QrCode.Ecl.M))
        assertTrue(QrCode.fits("a".repeat(2331), QrCode.Ecl.M))
        assertTrue(QrCode.fits(tooLong.dropLast(1), QrCode.Ecl.L))
    }

    @Test
    fun paymentCodeTextIsOneVisibleLine() {
        assertEquals(Support.Kind.QR, Support.Kind.of("qr"))
        assertEquals("wxp://f2f0Xyz", Support.qr("  wxp://f2f0Xyz \n"))
        assertEquals("https://example.com/支付", Support.qr("https://example.com/支付"))
        assertEquals("x".repeat(Support.QR_MAX), Support.qr("x".repeat(Support.QR_MAX)))
        assertNull(Support.qr(null))
        assertNull(Support.qr("   "))
        assertEquals("00020101 MERCHANT NAME", Support.qr("00020101 MERCHANT NAME"))
        assertNull(Support.qr("a\nb"))
        assertNull(Support.qr("a\tb"))
        assertNull(Support.qr("a\u0007b"))
        assertNull(Support.qr("a‎b"))
        assertNull(Support.qr("a‮b"))
        assertNull(Support.qr("a\uD800b"))
        assertNull(Support.qr("x".repeat(Support.QR_MAX + 1)))
        // (Within the characters but more than a QR Code at level M holds as UTF-8.)
        assertNull(Support.qr("码".repeat(1000)))
        assertEquals("码".repeat(700), Support.qr("码".repeat(700)))
    }
}
