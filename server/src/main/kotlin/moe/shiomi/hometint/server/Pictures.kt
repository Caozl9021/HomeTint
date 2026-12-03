// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.server

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** Pictures users give the server (payment codes, pictures of themselves) or it fetches for them, never kept as sent. */
object Pictures {
    /** Largest side of a payment code (the app scales its own to this). */
    const val CODE_SIDE = 1024
    const val CODE_BYTES_MAX = 4 shl 20
    /** A person's picture as kept: a square of this many px a side. */
    const val AVATAR_SIDE = 288
    /** Largest picture of a person taken in (sent or fetched). */
    const val AVATAR_BYTES_MAX = 1 shl 20
    /** Largest side of a person's picture before it is cropped and scaled. */
    private const val AVATAR_SOURCE_MAX = 2048
    private const val MIN_SIDE = 64
    private val PNG = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)

    init {
        // (Decoded in memory: no temporary files.)
        ImageIO.setUseCache(false)
    }

    /**
     * Pictures decoded at once, in all: a picture of a person fetched from GitHub may be 2048 px a side, some 50 MB while
     * it is drawn again, so many side by side could use up the server's memory. Waited for a while, then refused ("busy").
     */
    private val gate = java.util.concurrent.Semaphore(AT_ONCE)
    private const val AT_ONCE = 2

    private inline fun <T> decoding(block: () -> T): T {
        if (!gate.tryAcquire(20, java.util.concurrent.TimeUnit.SECONDS)) throw Rejected("busy", 503)
        try {
            return block()
        } finally {
            gate.release()
        }
    }

    /**
     * [bytes] as a PNG of our own: a PNG (the app sends only those) whose sides, read from its header before anything
     * is decoded, are within [MIN_SIDE]..[maxSide]; its pixels copied into a new picture and written again, so no
     * chunk, text or trailing data of the original survives. Null if it is anything else or doesn't decode ([square]:
     * or isn't square).
     */
    fun redraw(bytes: ByteArray, maxSide: Int, square: Boolean = false): ByteArray? {
        if (bytes.size < PNG.size || !bytes.copyOf(PNG.size).contentEquals(PNG)) return null
        return decoding { redrawNow(bytes, maxSide, square) }
    }

    private fun redrawNow(bytes: ByteArray, maxSide: Int, square: Boolean): ByteArray? {
        val reader = ImageIO.getImageReadersByFormatName("png").asSequence().firstOrNull() ?: return null
        return try {
            ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
                reader.setInput(input, true, true)
                val w = reader.getWidth(0)
                val h = reader.getHeight(0)
                if (w !in MIN_SIDE..maxSide || h !in MIN_SIDE..maxSide || (square && w != h)) return null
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
     * A person's picture as the server keeps it: [bytes], a PNG or a JPEG of at most [AVATAR_BYTES_MAX] whose sides (read
     * from its header before anything is decoded) are 1..[AVATAR_SOURCE_MAX] px, cropped to its middle square and scaled
     * to [AVATAR_SIDE] px (halved step by step, then bicubic, so a large one is not grainy), written as a new PNG: nothing
     * else of the original (metadata, text, trailing data) survives. Null if it is anything else or doesn't decode.
     */
    fun avatar(bytes: ByteArray): ByteArray? {
        if (bytes.size > AVATAR_BYTES_MAX) return null
        val format = when {
            bytes.size >= PNG.size && bytes.copyOf(PNG.size).contentEquals(PNG) -> "png"
            bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "jpeg"
            else -> return null
        }
        return decoding { avatarNow(bytes, format) }
    }

    private fun avatarNow(bytes: ByteArray, format: String): ByteArray? {
        val reader = ImageIO.getImageReadersByFormatName(format).asSequence().firstOrNull() ?: return null
        return try {
            ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
                reader.setInput(input, true, true)
                val w = reader.getWidth(0)
                val h = reader.getHeight(0)
                if (w !in 1..AVATAR_SOURCE_MAX || h !in 1..AVATAR_SOURCE_MAX) return null
                val img = reader.read(0)
                if (img.width != w || img.height != h) return null
                var side = minOf(w, h)
                var cur = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
                cur.setRGB(0, 0, side, side, img.getRGB((w - side) / 2, (h - side) / 2, side, side, null, 0, side), 0, side)
                while (side / 2 >= AVATAR_SIDE) {
                    side /= 2
                    cur = scaled(cur, side, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                }
                if (side != AVATAR_SIDE) cur = scaled(cur, AVATAR_SIDE, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                val pixels = cur.getRGB(0, 0, AVATAR_SIDE, AVATAR_SIDE, null, 0, AVATAR_SIDE)
                // (Opaque, as photos are: written without an alpha channel, a quarter smaller.)
                val opaque = pixels.all { (it ushr 24) == 0xFF }
                val out = BufferedImage(AVATAR_SIDE, AVATAR_SIDE, if (opaque) BufferedImage.TYPE_INT_RGB else BufferedImage.TYPE_INT_ARGB)
                out.setRGB(0, 0, AVATAR_SIDE, AVATAR_SIDE, pixels, 0, AVATAR_SIDE)
                ByteArrayOutputStream().also { if (!ImageIO.write(out, "png", it)) return null }.toByteArray()
            }
        } catch (e: Exception) {
            null
        } finally {
            reader.dispose()
        }
    }

    private fun scaled(img: BufferedImage, side: Int, interpolation: Any): BufferedImage {
        val out = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(img, 0, 0, side, side, null)
        } finally {
            g.dispose()
        }
        return out
    }

    /**
     * Whether a library's preview is a Monet icon (a mask: every pixel that shows is white or grey, none coloured), for
     * libraries from before the server kept what each preview is. Null when it can't be read (WebP: no reader here).
     */
    fun looksMono(bytes: ByteArray): Boolean? = try {
        val img = decoding { ImageIO.read(ByteArrayInputStream(bytes)) }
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
