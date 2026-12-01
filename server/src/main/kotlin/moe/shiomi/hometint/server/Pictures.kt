// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.server

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** Pictures users give the server (payment codes), never kept as sent. */
object Pictures {
    /** Largest side of a payment code (the app scales its own to this). */
    const val CODE_SIDE = 1024
    const val CODE_BYTES_MAX = 4 shl 20
    private const val MIN_SIDE = 64
    private val PNG = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)

    init {
        // (Decoded in memory: no temporary files.)
        ImageIO.setUseCache(false)
    }

    /**
     * [bytes] as a PNG of our own: a PNG (the app sends only those) whose sides, read from its header before anything
     * is decoded, are within [MIN_SIDE]..[maxSide]; its pixels copied into a new picture and written again, so no
     * chunk, text or trailing data of the original survives. Null if it is anything else or doesn't decode.
     */
    fun redraw(bytes: ByteArray, maxSide: Int): ByteArray? {
        if (bytes.size < PNG.size || !bytes.copyOf(PNG.size).contentEquals(PNG)) return null
        val reader = ImageIO.getImageReadersByFormatName("png").asSequence().firstOrNull() ?: return null
        return try {
            ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
                reader.setInput(input, true, true)
                val w = reader.getWidth(0)
                val h = reader.getHeight(0)
                if (w !in MIN_SIDE..maxSide || h !in MIN_SIDE..maxSide) return null
                val img = reader.read(0)
                if (img.width != w || img.height != h) return null
                val pixels = img.getRGB(0, 0, w, h, null, 0, w)
                val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                out.setRGB(0, 0, w, h, pixels, 0, w)
                ByteArrayOutputStream().also { if (!ImageIO.write(out, "png", it)) return null }.toByteArray()
            }
        } catch (e: Exception) {
            null
        } finally {
            reader.dispose()
        }
    }

    /**
     * Whether a library's preview is a Monet icon (a mask: every pixel that shows is white or grey, none coloured), for
     * libraries from before the server kept what each preview is. Null when it can't be read (WebP: no reader here).
     */
    fun looksMono(bytes: ByteArray): Boolean? = try {
        val img = ImageIO.read(ByteArrayInputStream(bytes)) ?: null
        img?.let {
            var shown = 0
            var coloured = 0
            val step = maxOf(1, minOf(it.width, it.height) / 64)
            for (y in 0 until it.height step step) for (x in 0 until it.width step step) {
                val p = it.getRGB(x, y)
                if ((p ushr 24) < 32) continue
                shown++
                val r = (p shr 16) and 0xff
                val g = (p shr 8) and 0xff
                val b = p and 0xff
                if (maxOf(r, g, b) - minOf(r, g, b) > 24) coloured++
            }
            shown > 0 && coloured * 50 < shown
        }
    } catch (e: Exception) {
        null
    }
}
