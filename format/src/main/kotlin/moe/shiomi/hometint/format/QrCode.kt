// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

import kotlin.math.abs

/**
 * A QR Code (ISO/IEC 18004) of some bytes, made here without a library: payment codes are kept as their text and drawn
 * again wherever they are shown ([Support.Kind.QR]), so no picture anyone sent is passed on. Byte mode (text in UTF-8),
 * the smallest version (1..40) that holds the bytes at the level asked for, and of the eight masks the one the
 * standard's penalty rules score lowest. [dark] tells each module; the 4-module quiet zone around it is the drawer's.
 */
class QrCode private constructor(
    /** 1..40: [size] is 17 + 4 × version modules. */
    val version: Int,
    val ecl: Ecl,
    /** The mask pattern, 0..7. */
    val mask: Int,
    private val modules: Array<BooleanArray>,
) {
    /** Modules a side (21..177), without the quiet zone. */
    val size: Int get() = modules.size

    /** Whether module ([x], [y]) is dark (column [x], row [y], from the top left; outside the symbol: light). */
    fun dark(x: Int, y: Int): Boolean = y in modules.indices && x in modules.indices && modules[y][x]

    /** The error correction level: about 7, 15, 25 or 30 % of the symbol may be lost. [bits]: as the format information says it. */
    enum class Ecl(internal val bits: Int) { L(1), M(0), Q(3), H(2) }

    /** The symbol being made: its modules, and which of them are function patterns (never data, never masked). */
    private class Grid(val version: Int) {
        val size = version * 4 + 17
        val dark = Array(size) { BooleanArray(size) }
        val function = Array(size) { BooleanArray(size) }

        private fun set(x: Int, y: Int, on: Boolean) {
            dark[y][x] = on
            function[y][x] = true
        }

        /** Timing, finder and alignment patterns, the version information, and the format information's place. */
        fun drawFunctionPatterns(ecl: Ecl) {
            for (i in 0 until size) {
                set(6, i, i % 2 == 0)
                set(i, 6, i % 2 == 0)
            }
            finder(3, 3)
            finder(size - 4, 3)
            finder(3, size - 4)
            val at = alignmentPositions(version)
            val n = at.size
            for (i in 0 until n) for (j in 0 until n) {
                // (Not over the finder patterns' corners.)
                if ((i == 0 && j == 0) || (i == 0 && j == n - 1) || (i == n - 1 && j == 0)) continue
                alignment(at[i], at[j])
            }
            // (Drawn again with the mask chosen; drawn now so the data keeps clear of it.)
            drawFormat(formatBits(ecl, 0))
            drawVersion()
        }

        /** A finder pattern centred on ([cx], [cy]), with its light separator. */
        private fun finder(cx: Int, cy: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val x = cx + dx
                val y = cy + dy
                val ring = maxOf(abs(dx), abs(dy))
                if (x in 0 until size && y in 0 until size) set(x, y, ring != 2 && ring != 4)
            }
        }

        private fun alignment(cx: Int, cy: Int) {
            for (dy in -2..2) for (dx in -2..2) set(cx + dx, cy + dy, maxOf(abs(dx), abs(dy)) != 1)
        }

        /** Both copies of the 15 format bits (bit 0 the lowest), and the module that is always dark. */
        fun drawFormat(bits: Int) {
            fun bit(i: Int) = (bits ushr i) and 1 != 0
            for (i in 0..5) set(8, i, bit(i))
            set(8, 7, bit(6))
            set(8, 8, bit(7))
            set(7, 8, bit(8))
            for (i in 9 until 15) set(14 - i, 8, bit(i))
            for (i in 0 until 8) set(size - 1 - i, 8, bit(i))
            for (i in 8 until 15) set(8, size - 15 + i, bit(i))
            set(8, size - 8, true)
        }

        /** Both copies of the 18 version bits (version 7 and up). */
        private fun drawVersion() {
            if (version < 7) return
            val bits = versionBits(version)
            for (i in 0 until 18) {
                val on = (bits ushr i) and 1 != 0
                val a = size - 11 + i % 3
                val b = i / 3
                set(a, b, on)
                set(b, a, on)
            }
        }

        /** The codewords, bit by bit, up and down two columns at a time from the bottom right (the timing column skipped). */
        fun drawCodewords(data: ByteArray) {
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                val upward = ((right + 1) and 2) == 0
                for (vert in 0 until size) for (j in 0..1) {
                    val x = right - j
                    val y = if (upward) size - 1 - vert else vert
                    if (!function[y][x] && i < data.size * 8) {
                        dark[y][x] = (data[i ushr 3].toInt() ushr (7 - (i and 7))) and 1 != 0
                        i++
                    }
                    // (The remainder bits, up to 7, stay light.)
                }
                right -= 2
            }
            check(i == data.size * 8)
        }

        /** Flips the data modules mask [mask] selects (twice: as they were). */
        fun applyMask(mask: Int) {
            for (y in 0 until size) for (x in 0 until size) {
                val flip = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> x * y % 2 + x * y % 3 == 0
                    6 -> (x * y % 2 + x * y % 3) % 2 == 0
                    else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                }
                if (flip && !function[y][x]) dark[y][x] = !dark[y][x]
            }
        }

        /**
         * The standard's penalty score: runs of five or more alike in a line (3, and 1 for each beyond), 2×2 blocks alike
         * (3 each), finder-like 1:1:3:1:1 runs with four light modules on a side (40 each), and dark modules away from half
         * (10 for each 5 %).
         */
        fun penalty(): Int {
            var score = 0
            for (y in 0 until size) score += linePenalty { dark[y][it] }
            for (x in 0 until size) score += linePenalty { dark[it][x] }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val c = dark[y][x]
                if (c == dark[y][x + 1] && c == dark[y + 1][x] && c == dark[y + 1][x + 1]) score += 3
            }
            val darkCount = dark.sumOf { row -> row.count { it } }
            val total = size * size
            // (The smallest k with (45 − 5k) % ≤ dark ≤ (55 + 5k) %; size is odd, so never exactly half.)
            val k = ((abs(darkCount * 20L - total * 10L) + total - 1) / total).toInt() - 1
            score += k * 10
            return score
        }

        private fun linePenalty(at: (Int) -> Boolean): Int {
            var score = 0
            var run = 1
            for (i in 1..size) {
                if (i < size && at(i) == at(i - 1)) {
                    run++
                } else {
                    if (run >= 5) score += run - 2
                    run = 1
                }
            }
            // (Outside the symbol is the quiet zone: light.)
            fun d(i: Int) = i in 0 until size && at(i)
            for (i in 0..size - 7) {
                if (d(i) && !d(i + 1) && d(i + 2) && d(i + 3) && d(i + 4) && !d(i + 5) && d(i + 6) &&
                    ((i - 4 until i).none(::d) || (i + 7..i + 10).none(::d))) score += 40
            }
            return score
        }
    }

    companion object {
        /** The most bytes any QR Code holds (version 40, level L). */
        val MAX_BYTES: Int get() = capacity(40, Ecl.L)

        /** [text] (as UTF-8) in the smallest QR Code that holds it at [ecl]; IllegalArgumentException when none does. */
        fun encode(text: String, ecl: Ecl = Ecl.M): QrCode = encode(text.toByteArray(Charsets.UTF_8), ecl)

        fun encode(data: ByteArray, ecl: Ecl = Ecl.M): QrCode = encode(data, ecl, -1)

        /** Whether a QR Code at [ecl] holds [text] (as UTF-8). */
        fun fits(text: String, ecl: Ecl = Ecl.M): Boolean = text.toByteArray(Charsets.UTF_8).size <= capacity(40, ecl)

        /** The most bytes version [version] holds at [ecl], in byte mode. */
        fun capacity(version: Int, ecl: Ecl): Int = (dataCodewords(version, ecl) * 8 - 4 - countBits(version)) / 8

        /** [encode] with mask [mask] (0..7), or the best one for -1 (tests read every mask back). */
        internal fun encode(data: ByteArray, ecl: Ecl, mask: Int): QrCode {
            require(mask in -1..7)
            val version = (1..40).firstOrNull { capacity(it, ecl) >= data.size } ?: throw IllegalArgumentException("${data.size} bytes don't fit in a QR Code at level $ecl")
            // The bit stream: byte mode (0100), the count, the bytes, up to four 0 bits ending it, 0 bits to the byte, then
            // the pad codewords 0xEC and 0x11 in turn.
            val codewords = ByteArray(dataCodewords(version, ecl))
            var bit = 0
            fun put(value: Int, count: Int) {
                for (i in count - 1 downTo 0) {
                    if ((value ushr i) and 1 != 0) codewords[bit ushr 3] = (codewords[bit ushr 3].toInt() or (0x80 ushr (bit and 7))).toByte()
                    bit++
                }
            }
            put(0b0100, 4)
            put(data.size, countBits(version))
            for (b in data) put(b.toInt() and 0xff, 8)
            put(0, minOf(4, codewords.size * 8 - bit))
            var pad = 0xEC
            for (i in (bit + 7) / 8 until codewords.size) {
                codewords[i] = pad.toByte()
                pad = pad xor (0xEC xor 0x11)
            }
            val g = Grid(version)
            g.drawFunctionPatterns(ecl)
            g.drawCodewords(withErrorCorrection(codewords, version, ecl))
            // (Each mask tried with its own format bits, which count towards the score too.)
            val chosen = if (mask >= 0) mask else (0..7).minBy { m ->
                g.applyMask(m)
                g.drawFormat(formatBits(ecl, m))
                g.penalty().also { g.applyMask(m) }
            }
            g.applyMask(chosen)
            g.drawFormat(formatBits(ecl, chosen))
            return QrCode(version, ecl, chosen, g.dark)
        }

        /** The 15 format bits for [ecl] and [mask]: 5 data bits, a BCH(15,5) remainder, XOR 101010000010010. */
        internal fun formatBits(ecl: Ecl, mask: Int): Int {
            val data = (ecl.bits shl 3) or mask
            var rem = data
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            return ((data shl 10) or rem) xor 0x5412
        }

        /** The 18 version bits: 6 data bits and a BCH(18,6) remainder (generator 0x1F25). */
        internal fun versionBits(version: Int): Int {
            var rem = version
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
            return (version shl 12) or rem
        }

        /** Bits of the byte count: 8 up to version 9, 16 from 10. */
        private fun countBits(version: Int) = if (version < 10) 8 else 16

        /** Modules left for codewords (and remainder bits) once the function patterns are drawn. */
        private fun rawModules(version: Int): Int {
            var n = (16 * version + 128) * version + 64
            if (version >= 2) {
                val align = version / 7 + 2
                n -= (25 * align - 10) * align - 55
                if (version >= 7) n -= 36
            }
            return n
        }

        private fun dataCodewords(version: Int, ecl: Ecl): Int =
            rawModules(version) / 8 - ECC_PER_BLOCK[ecl.ordinal][version] * BLOCKS[ecl.ordinal][version]

        /** The centres of the alignment patterns along each axis (none in version 1). */
        private fun alignmentPositions(version: Int): IntArray {
            if (version == 1) return IntArray(0)
            val n = version / 7 + 2
            val step = (version * 8 + n * 3 + 5) / (n * 4 - 4) * 2
            val out = IntArray(n)
            out[0] = 6
            var pos = version * 4 + 17 - 7
            for (i in n - 1 downTo 1) {
                out[i] = pos
                pos -= step
            }
            return out
        }

        /**
         * [data] split into the version's blocks (the last ones a codeword longer), each followed by its Reed–Solomon
         * codewords, interleaved: the blocks' first codewords, their second ones, and so on, then the error correction
         * codewords the same way.
         */
        private fun withErrorCorrection(data: ByteArray, version: Int, ecl: Ecl): ByteArray {
            val blocks = BLOCKS[ecl.ordinal][version]
            val eccLen = ECC_PER_BLOCK[ecl.ordinal][version]
            val raw = rawModules(version) / 8
            val shortBlocks = blocks - raw % blocks
            val shortLen = raw / blocks
            val divisor = rsDivisor(eccLen)
            // (Every block made as long as a long one: a short block's place for its missing data codeword is skipped.)
            val all = Array(blocks) { ByteArray(shortLen + 1) }
            var k = 0
            for (i in 0 until blocks) {
                val dat = data.copyOfRange(k, k + shortLen - eccLen + if (i < shortBlocks) 0 else 1)
                k += dat.size
                dat.copyInto(all[i])
                rsRemainder(dat, divisor).copyInto(all[i], shortLen + 1 - eccLen)
            }
            check(k == data.size)
            val out = ByteArray(raw)
            var n = 0
            for (i in 0..shortLen) for (j in 0 until blocks) {
                if (i != shortLen - eccLen || j >= shortBlocks) out[n++] = all[j][i]
            }
            check(n == raw)
            return out
        }

        /** x × y in GF(2⁸) modulo x⁸ + x⁴ + x³ + x² + 1 (0x11D). */
        private fun gfMul(x: Int, y: Int): Int {
            var z = 0
            for (i in 7 downTo 0) {
                z = (z shl 1) xor ((z ushr 7) * 0x11D)
                z = z xor (((y ushr i) and 1) * x)
            }
            return z
        }

        /** The generator polynomial of degree [degree], (x − α⁰)(x − α¹)…, highest coefficient (1) left out. */
        private fun rsDivisor(degree: Int): IntArray {
            val out = IntArray(degree)
            out[degree - 1] = 1
            var root = 1
            repeat(degree) {
                for (j in 0 until degree) {
                    out[j] = gfMul(out[j], root)
                    if (j + 1 < degree) out[j] = out[j] xor out[j + 1]
                }
                root = gfMul(root, 0x02)
            }
            return out
        }

        /** The error correction codewords of [data]: the remainder of its polynomial × x^degree divided by [divisor]. */
        private fun rsRemainder(data: ByteArray, divisor: IntArray): ByteArray {
            val out = IntArray(divisor.size)
            for (b in data) {
                val factor = (b.toInt() and 0xff) xor out[0]
                System.arraycopy(out, 1, out, 0, out.size - 1)
                out[out.size - 1] = 0
                for (i in out.indices) out[i] = out[i] xor gfMul(divisor[i], factor)
            }
            return ByteArray(out.size) { out[it].toByte() }
        }

        // ISO/IEC 18004 table 9, by level (L, M, Q, H) and version (index 0 unused).

        private val ECC_PER_BLOCK = arrayOf(
            intArrayOf(-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
            intArrayOf(-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28),
            intArrayOf(-1, 13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30, 24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
            intArrayOf(-1, 17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24, 30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        )

        private val BLOCKS = arrayOf(
            intArrayOf(-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25),
            intArrayOf(-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49),
            intArrayOf(-1, 1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18, 21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51, 53, 56, 59, 62, 65, 68),
            intArrayOf(-1, 1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19, 21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57, 60, 63, 66, 70, 74, 77, 81),
        )
    }
}
