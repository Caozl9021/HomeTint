// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.annotation.WorkerThread
import androidx.core.graphics.scale

/**
 * A profile picture as the community server takes it (docs/COMMUNITY.md): the picked picture's middle square, at most
 * [SIDE] px, as a PNG of our own of at most [MAX_BYTES] (smaller sides are tried until it fits). Decoded at a reduced
 * size from the start, so a large photo never takes more memory than a few of these squares; turned as its EXIF says.
 */
object AvatarPicture {
    /** The side sent (the server takes 64..512 px squares and keeps them at 288 px). */
    const val SIDE = 512
    const val MIN_SIDE = 64
    const val MAX_BYTES = 1 shl 20
    /** Sides tried in turn while the PNG is larger than [MAX_BYTES]. */
    val SIDES = intArrayOf(SIDE, 384, 256)
    /** A picture with a longer side is refused before it is decoded. */
    private const val MAX_SOURCE_SIDE = 20_000

    /** The sample size to decode a [width] × [height] picture with: halved while its shorter side stays at least [side]. */
    fun sampleSize(width: Int, height: Int, side: Int = SIDE): Int {
        var s = 1
        val short = minOf(width, height)
        while (short / (s * 2) >= side) s *= 2
        return s
    }

    /** The middle square of a [width] × [height] picture: left, top, side. */
    fun middleSquare(width: Int, height: Int): Triple<Int, Int, Int> {
        val side = minOf(width, height)
        return Triple((width - side) / 2, (height - side) / 2, side)
    }

    /** The side a [square] px square is sent at, at most [max] (never scaled up). */
    fun sideFor(square: Int, max: Int = SIDE): Int = minOf(square, max)

    /** The picture at [uri] made ready to upload, or null when it isn't a picture (or is smaller than [MIN_SIDE]). */
    @WorkerThread
    fun prepare(ctx: Context, uri: Uri): ByteArray? {
        val picture = runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                if (w <= 0 || h <= 0 || w > MAX_SOURCE_SIDE || h > MAX_SOURCE_SIDE) throw IllegalArgumentException("picture size")
                decoder.setTargetSampleSize(sampleSize(w, h))
                // (Pixels read back on the CPU: no hardware bitmap.)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull() ?: return null
        val (x, y, square) = middleSquare(picture.width, picture.height)
        if (square < MIN_SIDE) return null
        val cropped = Bitmap.createBitmap(picture, x, y, square, square)
        for (max in SIDES) {
            val side = sideFor(square, max)
            val png = Store.png(if (side == square) cropped else cropped.scale(side, side))
            if (png.size <= MAX_BYTES) return png
        }
        return null
    }
}
