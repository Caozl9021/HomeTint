// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.annotation.WorkerThread
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable

/**
 * A library's picture when its author gave it no cover: up to four of its icons in a 2 × 2 grid (one icon alone fills
 * it), colour icons first, Monet icons drawn in the app's current colours. Made when shown, never stored or exported.
 */
object Covers {
    private const val CELLS = 4

    /** For an installed library. */
    @WorkerThread
    fun forLibrary(ctx: Context, lib: LibraryRef, px: Int): Bitmap? {
        val icons = Store.libraryIcons(lib.id)
        val picked = (icons.filter { it.color } + icons.filter { !it.color }).take(CELLS)
        val cell = cellSize(px, picked.size)
        return grid(picked.mapNotNull { i ->
            if (i.color) Store.color(i.file) else Store.mask(i.file)?.let { Previews.themed(ctx, it.toDrawable(ctx.resources), cell) }
        }, px)
    }

    /** For a zip being previewed (nothing installed yet). */
    @WorkerThread
    fun forInspection(ctx: Context, s: Libraries.Inspection, px: Int): Bitmap? {
        val picked = (s.color.map { it to true } + s.mono.map { it to false }).take(CELLS)
        val cell = cellSize(px, picked.size)
        return grid(picked.mapNotNull { (e, color) ->
            if (color) Libraries.thumbnail(s.file, e.path, cell)
            else Libraries.thumbnail(s.file, e.path, 432)?.let { Previews.themed(ctx, it.toDrawable(ctx.resources), cell) }
        }, px)
    }

    /**
     * For a community library: [pictures] (up to four: the picture, and whether it is a Monet icon, which is drawn in
     * the app's colours as installed ones are).
     */
    fun forPictures(ctx: Context, pictures: List<Pair<Bitmap, Boolean>>, px: Int): Bitmap? {
        val picked = pictures.take(CELLS)
        val cell = cellSize(px, picked.size)
        return grid(picked.mapNotNull { (b, mono) -> if (mono) Previews.themed(ctx, b.toDrawable(ctx.resources), cell) else b }, px)
    }

    private fun cellSize(px: Int, n: Int) = if (n <= 1) px else (px - gap(px)) / 2

    private fun gap(px: Int) = maxOf(1, px / 16)

    private fun grid(cells: List<Bitmap>, px: Int): Bitmap? {
        if (cells.isEmpty() || px <= 0) return null
        val out = createBitmap(px, px)
        val c = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (cells.size == 1) {
            c.drawBitmap(cells[0], null, Rect(0, 0, px, px), paint)
            return out
        }
        val size = cellSize(px, cells.size)
        val step = size + gap(px)
        cells.forEachIndexed { i, b ->
            val x = (i % 2) * step
            val y = (i / 2) * step
            c.drawBitmap(b, null, Rect(x, y, x + size, y + size), paint)
        }
        return out
    }
}
